package com.example.fakeocat.network

import com.example.fakeocat.R

/** 从 API 获取到的单个模型信息 */
data class AiModel(
    val id: String,              // 模型标识符（如 "gpt-4o"、"claude-haiku-4-5"）
    val displayName: String = id // 人类可读名称（可选，Gemini 会提供）
)

data class AiProviderInfo(
    val id: String,
    val displayName: String,
    val profiles: List<EndpointProfile>,       // 替代原来的单一 URL + authScheme
) {
    /** 第一个 profile 为默认端点 */
    val defaultProfile: EndpointProfile get() = profiles.first()

    /** 兼容旧代码的便捷访问器（使用默认 profile） */
    val authScheme: AiAuthScheme get() = defaultProfile.authScheme
    val chatCompletionsUrl: String? get() = defaultProfile.chatCompletionsUrl
    val modelsEndpoint: String? get() = defaultProfile.modelsEndpoint
    val supportsModelList: Boolean get() = defaultProfile.supportsModelList

    /** 按 ID 查找 profile */
    fun getProfile(profileId: String): EndpointProfile? =
        profiles.firstOrNull { it.id == profileId }

    /** 是否有多个端点变体（用于 UI 决定是否显示端点选择器） */
    val hasMultipleProfiles: Boolean get() = profiles.size > 1
}

object AiProviderCatalog {
    val providers: List<AiProviderInfo> = listOf(
        AiProviderInfo(
            id = "openai",
            displayName = "ChatGPT (OpenAI)",
            profiles = listOf(
                EndpointProfile(
                    id = "direct",
                    displayNameRes = R.string.endpoint_openai_direct,
                    chatCompletionsUrl = "https://api.openai.com/v1/chat/completions",
                    modelsEndpoint = "https://api.openai.com/v1/models",
                    authScheme = AiAuthScheme.BearerToken,
                    apiProtocol = ApiProtocol.OpenAICompatible
                ),
                EndpointProfile(
                    id = "azure",
                    displayNameRes = R.string.endpoint_openai_azure,
                    chatCompletionsUrl = "https://{resource}.openai.azure.com/openai/deployments/{deployment}/chat/completions?api-version=2024-10-21",
                    modelsEndpoint = null,
                    authScheme = AiAuthScheme.AzureApiKey,
                    apiProtocol = ApiProtocol.AzureOpenAI,
                    supportsModelList = false,
                    extraConfigFields = listOf(
                        ExtraConfigField(key = "resource", displayNameRes = R.string.endpoint_config_resource, placeholder = "my-resource"),
                        ExtraConfigField(key = "deployment", displayNameRes = R.string.endpoint_config_deployment, placeholder = "gpt-4o")
                    )
                )
            )
        ),
        AiProviderInfo(
            id = "anthropic",
            displayName = "Claude (Anthropic)",
            profiles = listOf(
                EndpointProfile(
                    id = "direct",
                    displayNameRes = R.string.endpoint_anthropic_direct,
                    chatCompletionsUrl = "https://api.anthropic.com/v1/messages",
                    modelsEndpoint = "https://api.anthropic.com/v1/models",
                    authScheme = AiAuthScheme.AnthropicApiKeyHeader,
                    apiProtocol = ApiProtocol.AnthropicMessages,
                    supportsModelList = true
                ),
                EndpointProfile(
                    id = "aws_bedrock",
                    displayNameRes = R.string.endpoint_anthropic_bedrock,
                    chatCompletionsUrl = "https://bedrock-runtime.{region}.amazonaws.com/model/{model}/invoke-with-response-stream",
                    modelsEndpoint = null,
                    authScheme = AiAuthScheme.AwsSigV4,
                    apiProtocol = ApiProtocol.BedrockAnthropic,
                    supportsModelList = false,
                    extraConfigFields = listOf(
                        ExtraConfigField(key = "region", displayNameRes = R.string.endpoint_config_region, placeholder = "us-east-1"),
                        ExtraConfigField(key = "aws_access_key_id", displayNameRes = R.string.endpoint_config_aws_access_key_id, placeholder = "AKIA...", isSecret = false)
                    )
                ),
                EndpointProfile(
                    id = "gcp_vertex",
                    displayNameRes = R.string.endpoint_anthropic_vertex,
                    chatCompletionsUrl = "https://{region}-aiplatform.googleapis.com/v1/projects/{project}/locations/{region}/publishers/anthropic/models/{model}:streamRawPredict",
                    modelsEndpoint = null,
                    authScheme = AiAuthScheme.GcpOAuth2Bearer,
                    apiProtocol = ApiProtocol.VertexAnthropic,
                    supportsModelList = false,
                    extraConfigFields = listOf(
                        ExtraConfigField(key = "region", displayNameRes = R.string.endpoint_config_region, placeholder = "us-east5"),
                        ExtraConfigField(key = "project", displayNameRes = R.string.endpoint_config_project, placeholder = "my-project-123")
                    )
                )
            )
        ),
        AiProviderInfo(
            id = "gemini",
            displayName = "Gemini",
            profiles = listOf(
                EndpointProfile(
                    id = "ai_studio",
                    displayNameRes = R.string.endpoint_gemini_studio,
                    chatCompletionsUrl = "https://generativelanguage.googleapis.com/v1beta/models/{model}:streamGenerateContent?alt=sse",
                    modelsEndpoint = "https://generativelanguage.googleapis.com/v1beta/models",
                    authScheme = AiAuthScheme.GeminiApiKeyHeader,
                    apiProtocol = ApiProtocol.GeminiNative
                ),
                EndpointProfile(
                    id = "vertex_ai",
                    displayNameRes = R.string.endpoint_gemini_vertex,
                    chatCompletionsUrl = "https://{region}-aiplatform.googleapis.com/v1/projects/{project}/locations/{region}/publishers/google/models/{model}:streamGenerateContent?alt=sse",
                    modelsEndpoint = null,
                    authScheme = AiAuthScheme.GcpOAuth2Bearer,
                    apiProtocol = ApiProtocol.VertexGemini,
                    supportsModelList = false,
                    extraConfigFields = listOf(
                        ExtraConfigField(key = "region", displayNameRes = R.string.endpoint_config_region, placeholder = "us-central1"),
                        ExtraConfigField(key = "project", displayNameRes = R.string.endpoint_config_project, placeholder = "my-project-123")
                    )
                )
            )
        ),
        AiProviderInfo(
            id = "deepseek",
            displayName = "DeepSeek",
            profiles = listOf(
                EndpointProfile(
                    id = "direct",
                    displayNameRes = R.string.endpoint_deepseek_direct,
                    chatCompletionsUrl = "https://api.deepseek.com/v1/chat/completions",
                    modelsEndpoint = "https://api.deepseek.com/v1/models",
                    authScheme = AiAuthScheme.BearerToken,
                    apiProtocol = ApiProtocol.OpenAICompatible
                )
            )
        ),
        AiProviderInfo(
            id = "mimo",
            displayName = "小米 MiMo",
            profiles = listOf(
                EndpointProfile(
                    id = "pay_as_you_go",
                    displayNameRes = R.string.endpoint_mimo_payg,
                    chatCompletionsUrl = "https://api.xiaomimimo.com/v1/chat/completions",
                    modelsEndpoint = "https://api.xiaomimimo.com/v1/models",
                    authScheme = AiAuthScheme.BearerToken,
                    apiProtocol = ApiProtocol.OpenAICompatible
                ),
                EndpointProfile(
                    id = "token_plan",
                    displayNameRes = R.string.endpoint_mimo_token,
                    chatCompletionsUrl = "https://token-plan-cn.xiaomimimo.com/v1/chat/completions",
                    modelsEndpoint = "https://token-plan-cn.xiaomimimo.com/v1/models",
                    authScheme = AiAuthScheme.BearerToken,
                    apiProtocol = ApiProtocol.OpenAICompatible
                )
            )
        )
    )

    fun getProvider(id: String): AiProviderInfo? = providers.firstOrNull { it.id == id }

    /** 根据 provider ID + profile ID 获取端点配置 */
    fun getEndpoint(providerId: String, profileId: String?): EndpointProfile? {
        val provider = getProvider(providerId) ?: return null
        return if (profileId != null) provider.getProfile(profileId) else provider.defaultProfile
    }

    /** 获取 provider 的默认 profile */
    fun getDefaultProfile(providerId: String): EndpointProfile? =
        getProvider(providerId)?.defaultProfile

    /** 获取指定 provider 和 profile 的端点配置 */
    fun getProfile(providerId: String, profileId: String): EndpointProfile? =
        getProvider(providerId)?.getProfile(profileId)
}
