# AI implementation notes (Spring AI + Gemini)

This folder holds the learning notes for every AI feature in this app. There is **one `.md` file per implementation step**, so you can come back later and learn exactly how each part works.

Each note follows the same layout:
1. **What & why:** the concept in plain words
2. **The code:** the real files in this repo, explained
3. **How it works:** what happens at runtime, step by step
4. **Try it:** commands or experiments to run yourself
5. **Interview questions:** what you might be asked about it

## Index

| # | Note | Feature | Main files |
|---|---|---|---|
| 01 | [Setup: Spring AI + Google Gemini](01-setup-google-genai.md) | Dependencies, BOM, API key, Boot upgrade | `pom.xml`, `application.properties` |
| 02 | [ChatClient & system prompt](02-chatclient-and-system-prompt.md) | Calling the LLM, prompt templates, topics | `ai/InterviewChatService.java`, `prompts/interview-coach.st` |
| 03 | [Chat memory](03-chat-memory.md) | Follow-up questions remember context | `ai/AiConfig.java`, `InterviewChatService` |
| 04 | [Streaming responses](04-streaming-responses.md) | Answers appear word by word | `AiChatController.stream`, `SecurityConfig` |
| 05 | [Chat window frontend](05-chat-window-frontend.md) | Floating, draggable blue/white window on every page | `static/ai-chat/ai-chat.js`, `ai-chat.css` |
| 06 | [Validation, errors & AI security](06-validation-errors-security.md) | Input limits, 503 handling, prompt injection, XSS | `ChatRequest`, `AiExceptionHandler` |
| 07 | [Testing AI features](07-testing-ai-features.md) | Testing without calling the LLM | `test/.../ai/*Test.java` |
| 08 | [Question bank API](08-question-bank-api.md) | All 425 questions moved from HTML into JSON served by `/api/questions` (Phase 1 of Interview Practice) | `questions/*.json`, `question/QuestionBankService.java` |
| 09 | [Interview Practice: AI grading](09-interview-practice.md) | Mock tests with voice answers, AI grading against your notes (structured output + retrieval), reports, save to Misc | `practice/*`, `prompts/answer-grader.st`, `templates/practice.html` |
| 10 | [RAG: what it is and where we use it](10-rag-in-this-app.md) | Definition, our retrieval-augmented grading (exact lookup), RAG vs fine-tuning, embeddings and vector stores, interview key points, Phase 3 plan | `PracticeService.answer`, `AnswerGrader`, `answer-grader.st` |
| 11 | [Personal notes on every question](11-question-notes.md) | Note button on all tracker pages, saved per user in MySQL, editable, hidden until opened (not AI) | `note/*`, `static/notes/notes.js` |
| 12 | [AI-generated interview questions](12-ai-generated-questions.md) | Every practice question is written by Gemini from your notes (RAG for generation), with an answer key, no repeats, validated output | `practice/QuestionGenerator.java`, `prompts/question-generator.st` |

## Architecture at a glance

```
 Browser (any page)                         Spring Boot app
 ──────────────────                         ───────────────
 ai-chat.js  ──POST /api/ai/chat/stream──▶  JwtAuthenticationFilter (must be logged in)
   {message, topic, chatId}                      │
                                             AiChatController  (validates input)
                                                 │
                                             InterviewChatService
                                                 │  ChatClient.prompt()
                                                 │    .system(interview-coach.st + topic)
                                                 │    .user(message)
                                                 │    .advisors(MessageChatMemoryAdvisor)  ◀─▶ ChatMemory (last 20 msgs)
                                                 │    .stream()
                                                 ▼
                                             Google Gemini API (gemini-3.5-flash-lite)
   ◀──────── text chunks streamed back ──────────┘
 renders safe Markdown + code blocks
```

## Adding a new note

When a new AI feature is implemented (for example RAG, tool calling or MCP, from `SPRING_AI_LEARNING_PLAN.md`):
1. Create the next numbered file here, e.g. `08-rag-over-notes.md`, using the same five sections.
2. Add a row to the index table above.
3. Commit the note in the same branch as the code.
