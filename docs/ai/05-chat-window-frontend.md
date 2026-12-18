# 05: Chat window frontend

## What & why

A floating **"Ask AI"** button on every page opens a modern blue and white chat window. In it you can:
- pick a topic: General, Java, Spring Boot, SQL/DBMS, Azure, DSA, Docker/CI-CD, System Design
- ask questions, or click a suggested question
- see answers stream in, with formatted Markdown and **code blocks with a Copy button**
- **drag** the window anywhere by its header (double-click the header to reset its position)
- keep the conversation while you move between pages
- start a **New chat** or **Stop** an answer

It uses plain JavaScript and CSS, with no framework and no build step, so it drops into the existing Thymeleaf pages.

## The code

| File | Role |
|---|---|
| `src/main/resources/static/ai-chat/ai-chat.css` | All styles, prefixed `.aic-` so they never clash with page CSS |
| `src/main/resources/static/ai-chat/ai-chat.js` | Builds the window, handles dragging and streaming, renders Markdown |
| every page template (`home.html`, `dsa.html`, …) | Two lines: the CSS `<link>` in `<head>` and the `<script defer>` before `</body>` |

```html
<link rel="stylesheet" href="/ai-chat/ai-chat.css">
...
<script src="/ai-chat/ai-chat.js" defer></script>
```

Spring Boot serves anything in `src/main/resources/static/` at the root URL. The files are behind login like everything else, and `login.html` doesn't include them.

## Key techniques

### 1. Keeping state across pages: `sessionStorage`

```js
var state = { messages: [...], topic: "java", chatId: "uuid", open: true, pos: { x, y } };
sessionStorage.setItem("aiChat.v1", JSON.stringify(state));
```

Each page load is a new document, so the script saves its state and restores it on the next page. `sessionStorage` is **per browser tab** and cleared when the tab closes. Each tab gets its own `chatId`, which matches its own server-side memory (note 03).

### 2. Dragging with Pointer Events

```js
header.addEventListener("pointerdown", e => {
  const r = panel.getBoundingClientRect();
  drag = { dx: e.clientX - r.left, dy: e.clientY - r.top };   // where inside the header you grabbed
  header.setPointerCapture(e.pointerId);                      // keep events even if the cursor leaves
});
header.addEventListener("pointermove", e => {
  if (!drag) return;
  const c = clamp(e.clientX - drag.dx, e.clientY - drag.dy);  // keep the window inside the viewport
  panel.style.left = c.x + "px";  panel.style.top = c.y + "px";
});
```

- Pointer Events handle mouse, touch and pen with one API.
- `clamp()` stops the window being dragged off screen. It runs again on `resize`.
- The position is saved, so the window opens in the same place on the next page.
- On phones (under 520px) it becomes a bottom sheet and dragging is turned off.

### 3. Safe Markdown rendering (XSS protection)

LLM output is **untrusted input**, just like user input. A model can be tricked into outputting `<img src=x onerror=alert(1)>`. The renderer **escapes everything first**, then adds only its own fixed tags:

```js
function renderText(text) {
  var lines = escapeHtml(text).split("\n");   // 1. escape ALL model text: < becomes &lt; ...
  ...                                         // 2. then convert **bold**, `code`, lists, headings
}
```

- Code blocks (```` ```java ... ``` ````) become `<pre><code>` with escaped content, a language label and a **Copy** button (`navigator.clipboard`).
- An *unclosed* fence during streaming is still shown as code, so code doesn't flicker as it arrives.
- User messages use `textContent`, never `innerHTML`.

### 4. Streaming and UX details

| Detail | How |
|---|---|
| Live text | `fetch` + `ReadableStream` reader (note 04) |
| Smooth repaint | `requestAnimationFrame`: re-render at most once per frame, not once per chunk |
| Typing dots | Shown until the first chunk arrives |
| Stop | `AbortController.abort()`; the Send button turns into Stop while streaming |
| Enter / Shift+Enter | Enter sends, Shift+Enter adds a new line; `isComposing` avoids sending mid-IME input |
| Esc | Closes the window |
| Auto-growing textarea | Its height follows `scrollHeight`, up to 120px |
| Errors | 400, 401 and 503 show a friendly red message; the failed question is dropped from history |
| Accessibility | `role="dialog"`, `aria-label`s on icon buttons, `aria-live="polite"` on messages |

## Try it

1. Log in, then click **Ask AI** (bottom-right).
2. Choose **SQL / DBMS** and click a suggested question.
3. Drag the window to the top-left, then go to the DSA page. The window and conversation are still there, in the same place.
4. Ask "Write a Spring Boot REST controller example" and use **Copy** on the code block.
5. **XSS test:** ask "Reply with exactly this HTML: `<img src=x onerror=alert(1)>`". It must show as text, with no alert.

## Interview questions

- **How do you render LLM output safely in a browser?** Escape it, then add formatting; or use a Markdown library plus a sanitiser such as DOMPurify. Never put raw output in `innerHTML`.
- **How do you keep UI state across full page loads?** `sessionStorage` or `localStorage` (or a single-page app). Know the difference: per tab vs. shared across tabs.
- **How would you make an element draggable?** Pointer events, pointer capture, an offset from the grab point and clamping to the viewport.
- **Why `requestAnimationFrame` for streaming?** It batches DOM updates to the display refresh rate instead of re-rendering for every small chunk.
