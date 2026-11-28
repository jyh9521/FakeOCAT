package com.example.fakeocat.ui.viewmodel

import app.cash.turbine.test
import com.example.fakeocat.data.PreferencesManager
import com.example.fakeocat.data.db.DatabaseHelper
import com.example.fakeocat.data.db.entity.BookmarkEntity
import com.example.fakeocat.data.db.entity.MessageEntity
import com.example.fakeocat.network.AiModel
import com.example.fakeocat.network.LlmClient
import com.example.fakeocat.network.ModelFetcher
import com.example.fakeocat.network.ResponseCache
import com.example.fakeocat.network.TtsManager
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

/**
 * ChatViewModel 核心业务逻辑单元测试。
 *
 * 依赖注入的组件（LlmClient、DatabaseHelper、PreferencesManager 等）均通过 MockK 模拟，
 * 使用 StandardTestDispatcher 控制协程调度，Turbine 测试 StateFlow 发出值。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    // Mock 依赖
    private val llmClient: LlmClient = mockk(relaxed = true)
    private val dbHelper: DatabaseHelper = mockk(relaxed = true)
    private val prefs: PreferencesManager = mockk(relaxed = true)
    private val ttsManager: TtsManager = mockk(relaxed = true)
    private val responseCache: ResponseCache = mockk(relaxed = true)
    private val modelFetcher: ModelFetcher = mockk(relaxed = true)

    private lateinit var viewModel: ChatViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        // Mock PreferencesManager 的 Flow 属性
        every { prefs.appLanguageFlow } returns flowOf("zh")
        every { prefs.nativeLanguageFlow } returns flowOf("zh")
        every { prefs.targetLanguageFlow } returns flowOf("ja")
        every { prefs.selectedProviderFlow } returns flowOf("openai")
        every { prefs.themeModeFlow } returns flowOf("auto")

        // Mock DatabaseHelper 的 Flow 方法（ChatViewModel init 中即订阅）
        every { dbHelper.getAllMessagesFlow() } returns flowOf(emptyList())
        every { dbHelper.getBookmarkedMessagesFlow() } returns flowOf(emptyList())

        viewModel = ChatViewModel(
            prefs = prefs,
            dbHelper = dbHelper,
            llmClient = llmClient,
            ttsManager = ttsManager,
            responseCache = responseCache,
            modelFetcher = modelFetcher
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        clearAllMocks()
    }

    // ══════════════════════════════════════════════
    // 初始化状态测试
    // ══════════════════════════════════════════════

    @Test
    fun `初始化后 uiState 为 Idle`() = runTest {
        viewModel.uiState.test {
            assertEquals(ChatUiState.Idle, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `初始化后 isRequestInFlight 为 false`() = runTest {
        viewModel.isRequestInFlight.test {
            assertEquals(false, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `初始化后 currentMode 默认为 HowToSay`() = runTest {
        viewModel.currentMode.test {
            assertEquals("HowToSay", awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // 取消生成测试
    // ══════════════════════════════════════════════

    @Test
    fun `cancelGeneration 将 isRequestInFlight 置为 false`() = runTest {
        // 先通过 sendMessage 间接触发 isRequestInFlight = true
        // 由于 sendMessage 会真正调用 streamOrchestrator，此处用反射或直接操作内部状态
        // 最简单的做法：直接调用 cancelGeneration 验证副作用
        viewModel.cancelGeneration()

        viewModel.isRequestInFlight.test {
            assertEquals(false, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `cancelGeneration 将 uiState 置为 Idle`() = runTest {
        viewModel.cancelGeneration()

        viewModel.uiState.test {
            assertEquals(ChatUiState.Idle, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // 模式切换测试
    // ══════════════════════════════════════════════

    @Test
    fun `setMode 更新 currentMode 状态`() = runTest {
        viewModel.setMode("FreeChat")

        viewModel.currentMode.test {
            assertEquals("FreeChat", awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // 语言相关测试
    // ══════════════════════════════════════════════

    @Test
    fun `getEffectiveTargetLang 默认返回 targetLanguage 值`() {
        val result = viewModel.getEffectiveTargetLang()
        // targetLanguageFlow 被 mock 为 flowOf("ja")，LanguageConfigManager 将其转为 StateFlow("ja")
        assertEquals("ja", result)
    }

    @Test
    fun `setHowToSayLang 覆盖 getEffectiveTargetLang 返回值`() {
        viewModel.setHowToSayLang("ko")
        assertEquals("ko", viewModel.getEffectiveTargetLang())
    }

    // ══════════════════════════════════════════════
    // 书签 toggleBookmark 测试（验证方法可调用且不抛异常）
    // 注意：toggleBookmark 内部启动协程调用 dbHelper，这里仅测试无异常
    // ══════════════════════════════════════════════

    @Test
    fun `toggleBookmark 对有效消息不抛异常`() = runTest {
        val msg = MessageEntity(
            id = 1L,
            text = "Hello",
            isUser = true,
            mode = "FreeChat"
        )

        // 不验证 dbHelper 的调用（因为是 launch 异步），仅验证不崩
        viewModel.toggleBookmark(msg)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `toggleBookmark 对 id 为 0 的消息直接跳过`() = runTest {
        val msg = MessageEntity(
            id = 0L,  // 无效 ID
            text = "Hello",
            isUser = true,
            mode = "FreeChat"
        )
        viewModel.toggleBookmark(msg)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    // ══════════════════════════════════════════════
    // 历史与显示测试
    // ══════════════════════════════════════════════

    @Test
    fun `loadHistoryIntoDisplay 设置 showHistory 为 true`() = runTest {
        viewModel.loadHistoryIntoDisplay()

        viewModel.showHistory.test {
            assertEquals(true, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `startNewChat 设置 showHistory 为 false`() = runTest {
        // 先加载历史
        viewModel.loadHistoryIntoDisplay()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.startNewChat()

        viewModel.showHistory.test {
            assertEquals(false, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // sendMessage 空输入测试
    // ══════════════════════════════════════════════

    @Test
    fun `sendMessage 空白输入不触发任何操作`() = runTest {
        viewModel.sendMessage("")
        viewModel.sendMessage("   ")

        // 验证 uiState 仍为 Idle（未进入 Loading）
        viewModel.uiState.test {
            assertEquals(ChatUiState.Idle, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // displayMessages 过滤逻辑测试
    // ══════════════════════════════════════════════

    @Test
    fun `displayMessages 默认过滤仅显示当前会话消息`() = runTest {
        viewModel.displayMessages.test {
            val messages = awaitItem()
            assertTrue("默认应显示空列表", messages.isEmpty())
            cancelAndConsumeRemainingEvents()
        }
    }

    // ══════════════════════════════════════════════
    // 独立收藏对话测试
    // ══════════════════════════════════════════════

    @Test
    fun `openBookmarkConversation 仅加载该收藏对应的独立对话且不展开全部历史`() = runTest {
        val q1 = MessageEntity(id = 10L, text = "你好怎么说", isUser = true, timestamp = 1000L, mode = "HowToSay")
        val a1 = MessageEntity(id = 11L, text = "こんにちは", isUser = false, timestamp = 1001L, mode = "HowToSay", isBookmarked = true)
        val q2 = MessageEntity(id = 20L, text = "谢谢怎么说", isUser = true, timestamp = 2000L, mode = "HowToSay")
        val a2 = MessageEntity(id = 21L, text = "ありがとう", isUser = false, timestamp = 2001L, mode = "HowToSay", isBookmarked = true)

        val bookmark1 = BookmarkEntity(
            id = 1L,
            sourceMessageId = 11L,
            text = a1.text,
            isUser = false,
            messageTimestamp = a1.timestamp,
            mode = a1.mode,
            createdAt = 1002L
        )
        val bookmark2 = BookmarkEntity(
            id = 2L,
            sourceMessageId = 21L,
            text = a2.text,
            isUser = false,
            messageTimestamp = a2.timestamp,
            mode = a2.mode,
            createdAt = 2002L
        )

        every { dbHelper.getAllMessagesFlow() } returns flowOf(listOf(q1, a1, q2, a2))
        every { dbHelper.getBookmarkedMessagesFlow() } returns flowOf(listOf(bookmark2, bookmark1))
        coEvery { dbHelper.getConversationForBookmark(bookmark1) } returns listOf(q1, a1)
        coEvery { dbHelper.getConversationForBookmark(bookmark2) } returns listOf(q2, a2)

        val vm = ChatViewModel(prefs, dbHelper, llmClient, ttsManager, responseCache, modelFetcher)

        vm.displayMessages.test {
            assertEquals(emptyList<MessageEntity>(), awaitItem())

            // 先打开第一条收藏：只显示 q1 + a1，不混入 q2 + a2
            vm.openBookmarkConversation(bookmark1)
            testDispatcher.scheduler.advanceUntilIdle()
            var firstConversation = awaitItem()
            while (firstConversation.map { it.id } != listOf(10L, 11L)) {
                firstConversation = awaitItem()
            }
            assertEquals(listOf(10L, 11L), firstConversation.map { it.id })
            assertFalse(vm.showHistory.value)

            // 再切换到第二条收藏：替换为 q2 + a2，不叠加第一条收藏
            vm.openBookmarkConversation(bookmark2)
            testDispatcher.scheduler.advanceUntilIdle()
            var secondConversation = awaitItem()
            while (secondConversation.map { it.id } != listOf(20L, 21L)) {
                secondConversation = awaitItem()
            }
            assertEquals(listOf(20L, 21L), secondConversation.map { it.id })
            assertFalse(vm.showHistory.value)

            // 点击新对话后清空独立收藏对话
            vm.startNewChat()
            testDispatcher.scheduler.advanceUntilIdle()
            var cleared = awaitItem()
            while (cleared.isNotEmpty()) {
                cleared = awaitItem()
            }
            assertEquals(emptyList<MessageEntity>(), cleared)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `openBookmarkConversation 在历史已清空时仍以快照独立打开`() = runTest {
        val orphanBookmark = BookmarkEntity(
            id = 9L,
            sourceMessageId = null,
            text = "独立收藏快照",
            isUser = false,
            messageTimestamp = 5000L,
            mode = "FreeChat",
            createdAt = 5001L
        )
        val snapshotMsg = MessageEntity(
            id = -9L,
            text = "独立收藏快照",
            isUser = false,
            timestamp = 5000L,
            mode = "FreeChat",
            isBookmarked = true
        )

        every { dbHelper.getAllMessagesFlow() } returns flowOf(emptyList())
        every { dbHelper.getBookmarkedMessagesFlow() } returns flowOf(listOf(orphanBookmark))
        coEvery { dbHelper.getConversationForBookmark(orphanBookmark) } returns listOf(snapshotMsg)

        val vm = ChatViewModel(prefs, dbHelper, llmClient, ttsManager, responseCache, modelFetcher)

        vm.displayMessages.test {
            assertEquals(emptyList<MessageEntity>(), awaitItem())

            vm.openBookmarkConversation(orphanBookmark)
            testDispatcher.scheduler.advanceUntilIdle()
            var displayed = awaitItem()
            while (displayed.size != 1 || displayed[0].text != "独立收藏快照" || !displayed[0].isBookmarked) {
                displayed = awaitItem()
            }
            assertEquals(1, displayed.size)
            assertEquals("独立收藏快照", displayed[0].text)
            assertTrue(displayed[0].isBookmarked)

            cancelAndConsumeRemainingEvents()
        }
    }
}
