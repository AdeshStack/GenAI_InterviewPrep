# 07: Testing AI features

## What & why

LLM answers are **non-deterministic** (different wording every time), **slow**, **paid** and need a **network and an API key**. So unit tests must never call the real model. Instead:

| Level | What it tests | Calls the LLM? |
|---|---|---|
| **Unit** | Deterministic logic: topic mapping, conversation ids | No |
| **Controller slice** | HTTP contract: status codes, validation, JSON, streaming, error mapping | No (the service is mocked) |
| **Integration / evaluation** (future) | Real answer quality, using an LLM as judge | Yes, on demand only |

`mvn test` passes **without** `GEMINI_API_KEY` and offline, which is why it works in CI.

## The code

### Controller slice test (`src/test/java/com/big4/dsatracker/ai/AiChatControllerTest.java`)

```java
@WebMvcTest(AiChatController.class)
@AutoConfigureMockMvc(addFilters = false)      // security is covered by AuthControllerTest
class AiChatControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean InterviewChatService chatService;   // no ChatClient, no Gemini

    @Test
    void ask_returnsAnswerFromService() throws Exception {
        when(chatService.ask(CONVERSATION, "java", "What is JVM?")).thenReturn("JVM runs bytecode.");
        mockMvc.perform(post("/api/ai/chat").contentType(APPLICATION_JSON).content(...))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.answer").value("JVM runs bytecode."));
    }
```

- `@WebMvcTest` loads only the web layer, so it's fast. Spring AI auto-configuration isn't loaded.
- `@MockitoBean` (Spring Framework 6.2+, Boot 3.4+) replaces the older, deprecated `@MockBean`.
- **Design lesson:** the controller is easy to test because all AI logic sits in a service. Mocking the fluent `ChatClient` chain directly would be painful.

### Testing a streaming endpoint

```java
when(chatService.stream(...)).thenReturn(Flux.just("ACID stands for ", "Atomicity, ..."));

MvcResult result = mockMvc.perform(post("/api/ai/chat/stream")...)
        .andExpect(request().asyncStarted())   // 1. MVC started async processing
        .andReturn();

mockMvc.perform(asyncDispatch(result))         // 2. replay the async dispatch
        .andExpect(content().string("ACID stands for Atomicity, ..."));
```

A `Flux` return value starts a servlet async request, so the test needs the two-step `asyncStarted()` then `asyncDispatch()` pattern.

### What's covered

| Test | Checks |
|---|---|
| `ask_returnsAnswerFromService` | JSON contract |
| `stream_writesChunksAsPlainText` | Streaming, content type and joined chunks |
| `blankMessage_isRejected`, `tooLongMessage_isRejected`, `invalidChatId_isRejected` | 400, and the service is **never called** (no tokens wasted) |
| `aiFailure_returns503` | Error mapping |
| `clear_forgetsConversation`, `clear_withInvalidChatId_isRejected` | DELETE contract and validation. This test caught the `@Validated` 500 bug (note 06). |
| `InterviewChatServiceTest` | Topic fallback (injection guard) and per-user conversation ids |

## Try it

```bash
mvn test                                  # all tests, no API key needed
mvn test -Dtest=AiChatControllerTest      # only the AI controller tests
```

## Next step: evaluating real answers

Later (Day 30 of `SPRING_AI_LEARNING_PLAN.md`) you can add tests that **do** call Gemini, guarded so they only run when you ask:

```java
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "AI_IT", matches = "true")
class InterviewCoachEvaluationTest {
    // ask a real question, then use RelevancyEvaluator (an LLM as judge) to check the answer is on-topic
}
```

## Interview questions

- **How do you unit test code that calls an LLM?** Put the LLM behind a service or interface and mock it. Test prompts, parsing and validation deterministically.
- **How do you test answer *quality*?** Use evaluation sets, an LLM as judge (relevancy, faithfulness), human review, and run them on demand or nightly rather than in every CI build.
- **How do you test a streaming endpoint with MockMvc?** `asyncStarted()` followed by `asyncDispatch()`.
