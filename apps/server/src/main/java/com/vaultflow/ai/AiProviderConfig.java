package com.vaultflow.ai;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** BYOK  provider 配置：api_key 落库前由 CryptoService 加密，读取后解密。 */
@Data
@TableName("t_ai_provider_config")
public class AiProviderConfig {
    private String id;
    @TableField("user_id")
    private String userId;
    /** LLM / OCR / ASR */
    private String capability;
    @TableField("base_url")
    private String baseUrl;
    @TableField("encrypted_api_key")
    private String encryptedApiKey;
    @TableField("model_name")
    private String modelName;
    @TableField("is_default")
    private Boolean isDefault;
}
