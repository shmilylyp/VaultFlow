import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';

test('generated release manifest requires every requested architecture and installer signature', () => {
  const directory = mkdtempSync(join(tmpdir(), 'vaultflow-release-'));
  const tag = 'v1.4.0';
  const version = tag.slice(1);
  const filename = suffix => `VaultFlow_${version}_${suffix}`;
  const suffixes = ['x64-setup.exe', 'arm64-setup.exe', 'aarch64.app.tar.gz', 'x64.app.tar.gz', 'amd64.deb', 'arm64.deb', 'x64.AppImage', 'arm64.AppImage'];
  const build = mode => spawnSync(process.execPath, ['scripts/build-updater-manifest.mjs', directory, tag, mode], {
    encoding: 'utf8', env: { ...process.env, GITHUB_REPOSITORY: 'shmilylyp/VaultFlow', VAULTFLOW_UPDATE_BASE_URL: '' },
  });
  const manifest = () => JSON.parse(readFileSync(join(directory, 'latest.json'), 'utf8'));
  try {
    for (const suffix of suffixes) {
      writeFileSync(join(directory, filename(suffix)), `mapping fixture ${suffix}`);
      writeFileSync(join(directory, filename(suffix) + '.sig'), `signature fixture ${suffix}`);
    }
    assert.equal(build('all').status, 0);
    const { platforms } = manifest();
    assert.equal(Object.keys(platforms).length, 12);
    assert.ok(platforms['windows-aarch64-nsis'].url.endsWith(filename('arm64-setup.exe')));
    assert.ok(platforms['linux-x86_64-deb'].url.endsWith(filename('amd64.deb')));
    assert.ok(platforms['linux-aarch64-deb'].url.endsWith(filename('arm64.deb')));
    assert.ok(platforms['linux-x86_64-appimage'].url.endsWith(filename('x64.AppImage')));
    assert.ok(platforms['linux-aarch64-appimage'].url.endsWith(filename('arm64.AppImage')));
    assert.deepEqual(platforms['linux-x86_64'], platforms['linux-x86_64-appimage']);
    assert.deepEqual(platforms['linux-aarch64'], platforms['linux-aarch64-appimage']);
    rmSync(join(directory, filename('arm64.deb') + '.sig'));
    const incomplete = build('all');
    assert.notEqual(incomplete.status, 0);
    assert.match(incomplete.stderr, /linux-aarch64-deb/);
    assert.equal(build('base').status, 0);
    assert.equal(Object.keys(manifest().platforms).length, 4);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
