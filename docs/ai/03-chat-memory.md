# 03: Chat memory

## What & why

LLMs are **stateless**: every API call starts from nothing. If you ask "What is a HashMap?" and then "How is it different from TreeMap?", the model doesn't know what "it" means unless you **send the earlier messages again**.

"Chat memory" just means that: store the conversation on the server and re-send the recent part of it with every request.

## The code

### Memory bean (`ai/AiConfig.java`)

```java
@Bean
public ChatMemory chatMemory(ChatMemoryRepository repository,
                             @Value("${app.ai.chat.memory-size:20}") int memorySize) {
    return MessageWindowChatMemory.builder()
            .chatMemoryRepository(repository)
            .maxMessages(memorySize)
            .build();
}
```

| Piece | Role |
|---|---|
| `ChatMemoryRepository` | *Where* messages are stored. Spring AI auto-configures an in-memory one. |
| `MessageWindowChatMemory` | *Which* messages are kept: a **sliding window** of the last N (20 here) |
| `ChatMemory` | The API the advisor uses: `get`, `add`, `clear` by conversation id |

### Memory advisor (`InterviewChatService`)

```java
this.chatClient = builder
        .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
        .build();
...
.advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
```

An **advisor** is Spring AI's interceptor around a model call, like a servlet filter or Spring AOP advice. `MessageChatMemoryAdvisor`:
1. **Before** the call, loads this conversation's messages and adds them to the prompt.
2. **After** the call, saves the new user message and the assistant's answer.

### Conversation id: one per user and chat window

```java
static String conversationId(String username, String chatId) {
    return "interview-chat:" + username + ":" + chatId;
}
```

- `username` comes from the **JWT** (`@AuthenticationPrincipal`), never from the request body, so a user can't read someone else's conversation.
- `chatId` is a random UUID the browser makes for each chat window. **New chat** in the UI calls `DELETE /api/ai/chat?chatId=...` (which calls `chatMemory.clear(id)`) and starts a new id.

## How it works

```
Question 2: "How is it different from TreeMap?"

Prompt sent to Gemini:
  [system]     interview-coach rules...
  [user]       What is a HashMap?               ← from memory
  [assistant]  A HashMap stores key-value...    ← from memory
  [user]       How is it different from TreeMap? ← new
```

## Trade-offs to know

| Topic | Detail |
|---|---|
| **Cost** | Every remembered message is re-sent and paid for on *every* call. Bigger windows cost more and are slower. |
| **Context limit** | Without a window, long chats would eventually exceed the model's context size. |
| **In-memory storage** | Lost on restart, and not shared between several app instances. Fine for learning. For production, use a database repository, e.g. `spring-ai-starter-model-chat-memory-repository-jdbc`, or your own JPA `ChatMemoryRepository`. |
| **Other strategies** | Summarise old messages, or store them in a vector DB and retrieve only the relevant ones |

## Try it

1. In the chat window ask "What is a HashMap?", then "How is it different from TreeMap?". The follow-up works.
2. Click **New chat** (the + button) and ask the follow-up again. The model no longer knows what "it" is.
3. Set `app.ai.chat.memory-size=2` and restart: the model only remembers the last question and answer.

## Interview questions

- **LLMs are stateless, so how does a chatbot remember?** It stores the history server-side and re-sends a window of it with each request.
- **What is an advisor in Spring AI?** An interceptor around the model call; memory, RAG and logging are all advisors.
- **How do you isolate users' conversations?** Build the conversation id from the authenticated user, never from client input alone.
- **Why does a long chat get slower and more expensive?** More tokens are sent every turn. Fix it with a window, summarisation or retrieval.
