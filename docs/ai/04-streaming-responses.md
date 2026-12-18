# 04: Streaming responses

## What & why

An LLM generates its answer **token by token**. A full answer can take several seconds. With `call()` the user stares at a spinner; with `stream()` the text appears as it is generated, the way ChatGPT and Gemini do it. It *feels* much faster even though the total time is the same.

## The code

### Service: `stream()` returns a `Flux<String>` (`InterviewChatService`)

```java
public Flux<String> stream(String conversationId, String topic, String message) {
    return request(conversationId, topic, message)
            .stream()            // instead of .call()
            .content()           // Flux<String>: one element per chunk of text
            .onErrorResume(e -> {
                log.warn("AI chat stream failed ...");
                return Flux.just(STREAM_ERROR_MESSAGE);
            });
}
```

- `Flux` is from **Project Reactor** (it comes with Spring AI): an async stream of 0..N values.
- `onErrorResume`: once streaming has started, the HTTP status (200) has already been sent, so you can't switch to a 503. Instead the error is sent as a final chunk of text, which the window shows as a warning.

### Controller: return the Flux from Spring MVC (`AiChatController`)

```java
@PostMapping(value = "/stream", produces = MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8")
public Flux<String> stream(@Valid @RequestBody ChatRequest request,
                           @AuthenticationPrincipal UserDetails user) {
    return chatService.stream(conversationId(user, request.chatId()), request.topic(), request.message());
}
```

You don't need WebFlux. Spring MVC sees a `Flux<String>` and writes each element to the response **as it arrives** (chunked transfer encoding), using a servlet **async request**.

Why `text/plain` and not Server-Sent Events (`text/event-stream`)? SSE strips the leading space after `data:`, so tokens like `" world"` lose their space unless you wrap them in JSON. Plain text chunks keep the stream simple: the browser just appends them.

### The security gotcha (`SecurityConfig`)

```java
.authorizeHttpRequests(auth -> auth
        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
        ...
```

What happens without this:
1. The request arrives, `JwtAuthenticationFilter` authenticates it, and the controller returns the `Flux`. This is the **REQUEST** dispatch.
2. Streaming continues on an **ASYNC dispatch** of the same request.
3. `OncePerRequestFilter` (our JWT filter) does **not** run again on the async dispatch, so the security context is empty and Spring Security rejects it. The stream breaks with errors.

The fix allows the internal ASYNC and ERROR dispatches. It's safe because the original request was already authenticated in step 1; an outside client can't create an async dispatch.

### Browser: reading the stream (`ai-chat.js`)

```js
const res = await fetch("/api/ai/chat/stream", { method: "POST", body: ..., signal: controller.signal });
const reader = res.body.getReader();
const decoder = new TextDecoder();
while (true) {
  const { done, value } = await reader.read();
  if (done) break;
  answer.text += decoder.decode(value, { stream: true });   // { stream: true } keeps multi-byte chars intact
  // repaint at most once per animation frame
}
```

- The **Stop** button calls `controller.abort()` (an `AbortController`).
- `EventSource` isn't used because it only supports GET, and we POST a JSON body.

## How it works

```
Browser ──POST──▶ Controller returns Flux ──▶ Spring MVC starts async ──▶ Gemini streams tokens
   ▲                                                                          │
   └────────── chunk "A HashMap" ── chunk " stores" ── chunk " key-value" ◀───┘
```

## Try it

```bash
curl -N -b cookies.txt -X POST http://localhost:8094/api/ai/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message":"Explain JVM memory areas","topic":"java","chatId":"test-chat-0001"}'
```
`-N` turns off curl's buffering so you see the text arrive piece by piece.

**Experiment:** comment out the `dispatcherTypeMatchers` line, restart, and try the chat window. Look at what breaks, then restore it.

## Interview questions

- **Why stream LLM responses?** Lower *perceived* latency, the user sees progress, and they can stop early.
- **How do you stream from Spring MVC without WebFlux?** Return `Flux`, `SseEmitter` or `ResponseBodyEmitter`. MVC handles it with servlet async.
- **How do you report an error halfway through a stream?** The status is already sent, so send an error chunk or event, and log it server-side.
- **What's a dispatcher type, and why did async streaming break security?** See the gotcha above.
