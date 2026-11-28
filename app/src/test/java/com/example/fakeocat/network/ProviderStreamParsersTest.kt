package com.example.fakeocat.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderStreamParsersTest {

    @Test
    fun openai_parser_reads_delta_content() {
        val data = """{"choices":[{"delta":{"content":"hello"}}]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertEquals(ParsedSseChunk.Text("hello"), chunk)
    }

    @Test
    fun openai_parser_ignores_reasoning_content() {
        val data = """{"choices":[{"delta":{"reasoning_content":"思考过程..."}}]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun openai_parser_ignores_reasoning_field() {
        val data = """{"choices":[{"delta":{"reasoning":"thinking..."}}]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun openai_parser_extracts_content_and_ignores_reasoning() {
        val data = """{"choices":[{"delta":{"content":"main","reasoning_content":"思考"}}]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertEquals(ParsedSseChunk.Text("main"), chunk)
    }

    @Test
    fun openai_parser_falls_back_to_choice_text() {
        val data = """{"choices":[{"text":"completion text"}]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertEquals(ParsedSseChunk.Text("completion text"), chunk)
    }

    @Test
    fun openai_parser_reads_output_text() {
        val data = """{"output_text":"fallback text"}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertEquals(ParsedSseChunk.Text("fallback text"), chunk)
    }

    @Test
    fun openai_parser_reads_top_level_text() {
        val data = """{"text":"top level text"}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertEquals(ParsedSseChunk.Text("top level text"), chunk)
    }

    @Test
    fun openai_parser_ignores_empty_choices() {
        val data = """{"choices":[]}"""
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, data)
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun openai_parser_handles_done_token() {
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, "[DONE]")
        assertTrue(chunk is ParsedSseChunk.Done)
    }

    @Test
    fun openai_parser_handles_done_type() {
        val chunk = ProviderStreamParsers.openAiCompatible.parse("done", """{"type":"done"}""")
        assertTrue(chunk is ParsedSseChunk.Done)
    }

    @Test
    fun openai_parser_ignores_invalid_json() {
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, "not json")
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun openai_parser_ignores_heartbeat() {
        val chunk = ProviderStreamParsers.openAiCompatible.parse(null, ": heart beat")
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun anthropic_parser_reads_delta_text_and_done_type() {
        val textChunk = ProviderStreamParsers.anthropic.parse(
            "content_block_delta",
            """{"type":"content_block_delta","delta":{"text":"abc"}}"""
        )
        assertEquals(ParsedSseChunk.Text("abc"), textChunk)

        val doneChunk = ProviderStreamParsers.anthropic.parse("message_stop", "{}")
        assertTrue(doneChunk is ParsedSseChunk.Done)
    }

    @Test
    fun anthropic_parser_handles_completion_stop() {
        val chunk = ProviderStreamParsers.anthropic.parse("completion_stop", """{"type":"completion_stop"}""")
        assertTrue(chunk is ParsedSseChunk.Done)
    }

    @Test
    fun gemini_parser_reads_candidates_text() {
        val data = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"text": "gemini text"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val chunk = ProviderStreamParsers.gemini.parse(null, data)
        assertEquals(ParsedSseChunk.Text("gemini text"), chunk)
    }

    @Test
    fun gemini_parser_handles_done_via_response_completed() {
        val chunk = ProviderStreamParsers.gemini.parse("response.completed", "{}")
        assertTrue(chunk is ParsedSseChunk.Done)
    }

    @Test
    fun gemini_parser_ignores_empty_candidates() {
        val data = """{"candidates":[]}"""
        val chunk = ProviderStreamParsers.gemini.parse(null, data)
        assertTrue(chunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun gemini_parser_detects_error_response() {
        val data = """{"error":{"code":400,"message":"API key not valid","status":"INVALID_ARGUMENT"}}"""
        val chunk = ProviderStreamParsers.gemini.parse(null, data)
        assertTrue("应检测到错误响应", chunk is ParsedSseChunk.Text)
        val text = (chunk as ParsedSseChunk.Text).value
        assertTrue("应包含错误码", text.contains("400"))
        assertTrue("应包含错误消息", text.contains("API key not valid"))
        assertTrue("应包含状态", text.contains("INVALID_ARGUMENT"))
    }

    @Test
    fun anthropic_parser_ignores_thinking_delta() {
        val thinkingChunk = ProviderStreamParsers.anthropic.parse(
            "content_block_delta",
            """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"internal thought"}}"""
        )
        assertTrue(thinkingChunk is ParsedSseChunk.Ignore)
    }

    @Test
    fun gemini_parser_skips_thought_parts_and_reads_answer() {
        val data = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"thought": true, "text": "internal reasoning"},
                      {"text": "final answer"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val chunk = ProviderStreamParsers.gemini.parse(null, data)
        assertEquals(ParsedSseChunk.Text("final answer"), chunk)
    }

    @Test
    fun for_provider_routes_to_expected_behavior() {
        val fallback = ProviderStreamParsers.forProvider("unknown").parse(null, """{"choices":[{"delta":{"content":"ok2"}}]}""")
        assertEquals(ParsedSseChunk.Text("ok2"), fallback)
    }

    // ══════════════════════════════════════════════
    // forProtocol 路由测试
    // ══════════════════════════════════════════════

    @Test
    fun forProtocol_OpenAICompatible_routes_to_openai_parser() {
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.OpenAICompatible)
            .parse(null, """{"choices":[{"delta":{"content":"hi"}}]}""")
        assertEquals(ParsedSseChunk.Text("hi"), chunk)
    }

    @Test
    fun forProtocol_AzureOpenAI_routes_to_openai_parser() {
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.AzureOpenAI)
            .parse(null, """{"choices":[{"delta":{"content":"azure hi"}}]}""")
        assertEquals(ParsedSseChunk.Text("azure hi"), chunk)
    }

    @Test
    fun forProtocol_AnthropicMessages_routes_to_anthropic_parser() {
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.AnthropicMessages)
            .parse("content_block_delta", """{"type":"content_block_delta","delta":{"text":"hi"}}""")
        assertEquals(ParsedSseChunk.Text("hi"), chunk)
    }

    @Test
    fun forProtocol_BedrockAnthropic_routes_to_anthropic_parser() {
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.BedrockAnthropic)
            .parse("content_block_delta", """{"type":"content_block_delta","delta":{"text":"bedrock"}}""")
        assertEquals(ParsedSseChunk.Text("bedrock"), chunk)
    }

    @Test
    fun forProtocol_VertexAnthropic_routes_to_anthropic_parser() {
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.VertexAnthropic)
            .parse("message_stop", "{}")
        assertTrue(chunk is ParsedSseChunk.Done)
    }

    @Test
    fun forProtocol_GeminiNative_routes_to_gemini_parser() {
        val data = """{"candidates":[{"content":{"parts":[{"text":"gemini"}]}}]}"""
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.GeminiNative)
            .parse(null, data)
        assertEquals(ParsedSseChunk.Text("gemini"), chunk)
    }

    @Test
    fun forProtocol_VertexGemini_routes_to_gemini_parser() {
        val data = """{"candidates":[{"content":{"parts":[{"text":"vertex"}]}}]}"""
        val chunk = ProviderStreamParsers.forProtocol(ApiProtocol.VertexGemini)
            .parse(null, data)
        assertEquals(ParsedSseChunk.Text("vertex"), chunk)
    }

    @Test
    fun forProtocol_all_protocols_covered() {
        // 验证所有 ApiProtocol 都有对应的解析器，不会抛异常
        ApiProtocol.entries.forEach { protocol ->
            val parser = ProviderStreamParsers.forProtocol(protocol)
            assertNotNull("Parser for $protocol should not be null", parser)
        }
    }

    @Test
    fun for_provider_anthropic_routes_correctly() {
        val chunk = ProviderStreamParsers.forProvider("anthropic")
            .parse("content_block_delta", """{"type":"content_block_delta","delta":{"text":"hi"}}""")
        assertEquals(ParsedSseChunk.Text("hi"), chunk)
    }

    @Test
    fun for_provider_gemini_routes_correctly() {
        val chunk = ProviderStreamParsers.forProvider("gemini")
            .parse(null, """{"candidates":[{"content":{"parts":[{"text":"hi"}]}}]}""")
        assertEquals(ParsedSseChunk.Text("hi"), chunk)
    }
}

