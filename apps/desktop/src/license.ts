/** 设备指纹、RSA 签名激活凭证离线验签与 30 天宽限期。 */
import { ApiError } from '@vaultflow/api-sdk';

const DEVICE_KEY = 'vaultflow.device-fingerprint.v1';
const CRED_KEY = 'vaultflow.activation-credential.v1';
const PUBKEY_KEY = 'vaultflow.license-pubkey.v1';
export const OFFLINE_GRACE_DAYS = 30;

export interface CredentialPayload {
  sub: string;
  plan: 'PRO' | 'CLOUD';
  exp: number;
  quota: number;
  dev: string;
  iat: number;
  jti: string;
}

export interface OfflineEntitlement {
  planType: 'PRO' | 'CLOUD';
  expireAt: number;
  quota: number;
  issuedAt: number;
  validUntil: number;
}

function toHex(bytes: Uint8Array): string {
  return Array.from(bytes).map((b) => b.toString(16).padStart(2, '0')).join('');
}

function fallbackHash(input: string): string {
  let h = 0x811c9dc5;
  let out = '';
  for (let round = 0; round < 4; round += 1) {
    for (let i = 0; i < input.length; i += 1) {
      h ^= input.charCodeAt(i) + round * 31;
      h = Math.imul(h, 0x01000193) >>> 0;
    }
    out += h.toString(16).padStart(8, '0');
  }
  return out;
}

async function sha256Hex(input: string): Promise<string> {
  if (globalThis.crypto?.subtle) {
    try {
      const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(input));
      return toHex(new Uint8Array(digest));
    } catch { /* 回退到稳定摘要 */ }
  }
  return fallbackHash(input);
}

/** 稳定设备指纹：首次生成随机标识并持久化，随后取 SHA-256 十六进制。 */
export async function getDeviceFingerprint(): Promise<string> {
  let seed = '';
  try { seed = localStorage.getItem(DEVICE_KEY) || ''; } catch { /* 忽略 */ }
  if (!seed) {
    const random = typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`;
    seed = `vaultflow-desktop-${random}`;
    try { localStorage.setItem(DEVICE_KEY, seed); } catch { /* 忽略 */ }
  }
  return sha256Hex(seed);
}

export function getDeviceName(): string {
  const platform = navigator.platform || 'Desktop';
  const short = platform.length > 48 ? platform.slice(0, 48) : platform;
  return `VaultFlow 桌面端 · ${short}`;
}

function base64UrlToBytes(value: string): Uint8Array<ArrayBuffer> {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(new ArrayBuffer(binary.length));
  for (let i = 0; i < binary.length; i += 1) out[i] = binary.charCodeAt(i);
  return out;
}

async function importPublicKey(pem: string): Promise<CryptoKey> {
  const body = pem.replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
  return crypto.subtle.importKey(
    'spki',
    base64UrlToBytes(body),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['verify'],
  );
}

/** 离线验签；签名无效或格式错误返回 null。 */
export async function verifyCredential(token: string, pem: string): Promise<CredentialPayload | null> {
  try {
    const parts = token.split('.');
    if (parts.length !== 2 || !pem) return null;
    const key = await importPublicKey(pem);
    const valid = await crypto.subtle.verify(
      'RSASSA-PKCS1-v1_5',
      key,
      base64UrlToBytes(parts[1]),
      new TextEncoder().encode(parts[0]),
    );
    if (!valid) return null;
    return JSON.parse(new TextDecoder().decode(base64UrlToBytes(parts[0]))) as CredentialPayload;
  } catch {
    return null;
  }
}

export async function cacheCredential(credential: string | null, publicKeyPem?: string): Promise<void> {
  try {
    if (publicKeyPem) localStorage.setItem(PUBKEY_KEY, publicKeyPem);
    if (credential) localStorage.setItem(CRED_KEY, credential);
    else localStorage.removeItem(CRED_KEY);
  } catch { /* 忽略存储受限 */ }
}

export function cachedPublicKey(): string {
  try { return localStorage.getItem(PUBKEY_KEY) || ''; } catch { return ''; }
}

/** 断网时读取本地签名凭证；30 天宽限期内返回有效权益，否则 null。 */
export async function readOfflineEntitlement(userId: string | null): Promise<OfflineEntitlement | null> {
  try {
    const token = localStorage.getItem(CRED_KEY);
    const pem = cachedPublicKey();
    if (!token || !pem || !userId) return null;
    const payload = await verifyCredential(token, pem);
    if (!payload || payload.sub !== userId || (payload.plan !== 'PRO' && payload.plan !== 'CLOUD')) return null;
    const nowSec = Math.floor(Date.now() / 1000);
    const grace = OFFLINE_GRACE_DAYS * 86400;
    if (nowSec - payload.iat > grace || nowSec > payload.exp + grace) return null;
    return {
      planType: payload.plan,
      expireAt: payload.exp,
      quota: payload.quota || 3,
      issuedAt: payload.iat,
      validUntil: Math.min(payload.iat + grace, payload.exp + grace),
    };
  } catch {
    return null;
  }
}

/** 权益不足（HTTP 403）统一引导到「权益与许可」。 */
export function isEntitlementError(error: unknown): boolean {
  if (error instanceof ApiError && error.code === 403) return true;
  return error instanceof Error && /Pro 权益|多源同步适配器需要|高级 MCP 工具|设备.*上限/.test(error.message);
}
