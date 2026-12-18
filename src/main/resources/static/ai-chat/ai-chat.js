/*
 * Interview AI Coach: floating chat window shown on every page.
 *
 * - Streams answers from POST /api/ai/chat/stream (Spring AI ChatClient + Gemini)
 * - Draggable by its header; position, open state, topic and messages survive page changes
 *   (sessionStorage = per browser tab, cleared when the tab closes)
 * - Renders a small, safe subset of Markdown: every piece of model text is HTML-escaped
 *   BEFORE formatting is applied, so model output can never inject HTML/JS (XSS).
 *
 * Learn more: docs/ai/05-chat-window-frontend.md
 */
(function () {
  "use strict";
  if (window.__aiChatLoaded) return;
  window.__aiChatLoaded = true;

  var STORE_KEY = "aiChat.v1";
  var MAX_LEN = 2000;

  var TOPICS = [
    { id: "general", label: "General" },
    { id: "java", label: "Java" },
    { id: "spring-boot", label: "Spring Boot" },
    { id: "sql", label: "SQL / DBMS" },
    { id: "azure", label: "Azure" },
    { id: "dsa", label: "DSA" },
    { id: "docker", label: "Docker / CI-CD" },
    { id: "system-design", label: "System Design" }
  ];

  var SUGGESTIONS = {
    "general": ["Tell me about yourself: how should I answer as a Java backend developer?", "What are REST API best practices?", "Explain SOLID principles with an example"],
    "java": ["How does HashMap work internally?", "Difference between synchronized and ReentrantLock?", "Explain Java 8 streams with an example"],
    "spring-boot": ["How does Spring Boot auto-configuration work?", "Explain JWT authentication in Spring Security", "@Component vs @Bean vs @Service?"],
    "sql": ["Explain database indexing and when it hurts", "What are ACID properties?", "Find the second highest salary in SQL"],
    "azure": ["App Service vs AKS vs Azure Functions?", "How do you deploy Spring Boot to Azure?", "What is Azure Key Vault used for?"],
    "dsa": ["How do I recognise a sliding window problem?", "Explain BFS vs DFS with Java code", "Time complexity of HashMap operations?"],
    "docker": ["Write a Dockerfile for a Spring Boot app", "Docker image vs container?", "Explain a CI/CD pipeline with Jenkins"],
    "system-design": ["Design a URL shortener", "How would you add caching to a REST API?", "Monolith vs microservices: trade-offs?"]
  };

  // ---------- state ----------
  var state = load() || {};
  state.messages = state.messages || [];
  state.topic = state.topic || "general";
  state.chatId = state.chatId || newChatId();
  var streaming = null; // AbortController while an answer is streaming

  function load() {
    try { return JSON.parse(sessionStorage.getItem(STORE_KEY)); } catch (e) { return null; }
  }
  function save() {
    try { sessionStorage.setItem(STORE_KEY, JSON.stringify(state)); } catch (e) { /* storage full: ignore */ }
  }
  function newChatId() {
    if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
    return "c" + Date.now().toString(36) + Math.random().toString(36).slice(2, 10);
  }

  // ---------- icons ----------
  var ICON = {
    chat: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>',
    spark: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9z"/><path d="M19 17l.8 2.2L22 20l-2.2.8L19 23l-.8-2.2L16 20l2.2-.8z"/></svg>',
    reset: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>',
    close: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M18 6L6 18M6 6l12 12"/></svg>',
    send: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 2L11 13"/><path d="M22 2l-7 20-4-9-9-4z"/></svg>',
    stop: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="6" width="12" height="12" rx="2"/></svg>'
  };

  // ---------- DOM ----------
  var launcher = el("button", "aic-launcher", ICON.chat + "<span>Ask AI</span>");
  launcher.type = "button";
  launcher.setAttribute("aria-label", "Open Interview AI Coach");

  var panel = el("section", "aic-panel");
  panel.setAttribute("role", "dialog");
  panel.setAttribute("aria-label", "Interview AI Coach");
  panel.innerHTML =
    '<header class="aic-header" title="Drag to move · double-click to reset position">' +
      '<div class="aic-avatar">' + ICON.spark + '</div>' +
      '<div class="aic-title"><strong>Interview AI Coach</strong><span>Java · Spring Boot · Azure · SQL · DSA</span></div>' +
      '<button type="button" class="aic-icon-btn" data-act="reset" title="New chat" aria-label="New chat">' + ICON.reset + '</button>' +
      '<button type="button" class="aic-icon-btn" data-act="close" title="Close" aria-label="Close">' + ICON.close + '</button>' +
    '</header>' +
    '<nav class="aic-topics" aria-label="Topic"></nav>' +
    '<div class="aic-messages" aria-live="polite"></div>' +
    '<form class="aic-input">' +
      '<textarea rows="1" maxlength="' + MAX_LEN + '" placeholder="Ask an interview question…" aria-label="Your question"></textarea>' +
      '<button type="submit" class="aic-send" aria-label="Send">' + ICON.send + '</button>' +
    '</form>' +
    '<div class="aic-footer">AI can make mistakes. Verify important answers.</div>';

  var header = panel.querySelector(".aic-header");
  var topicsBar = panel.querySelector(".aic-topics");
  var list = panel.querySelector(".aic-messages");
  var form = panel.querySelector(".aic-input");
  var input = form.querySelector("textarea");
  var sendBtn = form.querySelector(".aic-send");

  TOPICS.forEach(function (t) {
    var chip = el("button", "aic-chip", "");
    chip.type = "button";
    chip.textContent = t.label;
    chip.dataset.topic = t.id;
    topicsBar.appendChild(chip);
  });

  function el(tag, cls, html) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (html) n.innerHTML = html;
    return n;
  }

  // ---------- safe markdown ----------
  function escapeHtml(s) {
    return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }

  function inline(escaped) {
    return escaped
      .replace(/`([^`]+)`/g, "<code>$1</code>")
      .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
      .replace(/(^|[^*])\*([^*\n]+)\*/g, "$1<em>$2</em>");
  }

  function renderText(text) {
    var lines = escapeHtml(text).split("\n");
    var out = [], listType = null, para = [];
    function flushPara() { if (para.length) { out.push("<p>" + inline(para.join("<br>")) + "</p>"); para = []; } }
    function closeList() { if (listType) { out.push("</" + listType + ">"); listType = null; } }
    lines.forEach(function (line) {
      var m;
      if ((m = line.match(/^\s*[-*•]\s+(.*)$/))) {
        flushPara(); if (listType !== "ul") { closeList(); out.push("<ul>"); listType = "ul"; }
        out.push("<li>" + inline(m[1]) + "</li>");
      } else if ((m = line.match(/^\s*\d+[.)]\s+(.*)$/))) {
        flushPara(); if (listType !== "ol") { closeList(); out.push("<ol>"); listType = "ol"; }
        out.push("<li>" + inline(m[1]) + "</li>");
      } else if ((m = line.match(/^#{1,6}\s+(.*)$/))) {
        flushPara(); closeList(); out.push("<h4>" + inline(m[1]) + "</h4>");
      } else if ((m = line.match(/^&gt;\s?(.*)$/))) {
        flushPara(); closeList(); out.push("<blockquote>" + inline(m[1]) + "</blockquote>");
      } else if (line.trim() === "") {
        flushPara(); closeList();
      } else {
        closeList(); para.push(line);
      }
    });
    flushPara(); closeList();
    return out.join("");
  }

  // Splits on ``` fences. An unclosed fence (still streaming) is rendered as code too.
  function renderMarkdown(md) {
    var html = [], parts = md.split("```");
    parts.forEach(function (part, i) {
      if (i % 2 === 0) { html.push(renderText(part)); return; }
      var nl = part.indexOf("\n");
      var lang = nl === -1 ? "" : part.slice(0, nl).trim();
      var code = nl === -1 ? part : part.slice(nl + 1);
      if (!/^[\w+#.-]{0,20}$/.test(lang)) { code = part; lang = ""; }
      html.push('<div class="aic-code"><div class="aic-code-head"><span>' + escapeHtml(lang || "code") +
        '</span><button type="button" class="aic-copy">Copy</button></div><pre><code>' +
        escapeHtml(code.replace(/\n$/, "")) + "</code></pre></div>");
    });
    return html.join("");
  }

  // ---------- rendering ----------
  function bubble(role) {
    var row = el("div", "aic-msg " + (role === "user" ? "aic-user" : "aic-assistant"));
    var b = el("div", "aic-bubble");
    row.appendChild(b);
    list.appendChild(row);
    return b;
  }

  function paint(b, msg) {
    if (msg.role === "user") b.textContent = msg.text;     // user text: plain text only
    else b.innerHTML = renderMarkdown(msg.text);            // model text: escaped markdown
  }

  function renderAll() {
    list.innerHTML = "";
    if (!state.messages.length) renderWelcome();
    state.messages.forEach(function (m) { paint(bubble(m.role), m); });
    topicsBar.querySelectorAll(".aic-chip").forEach(function (c) {
      c.classList.toggle("aic-active", c.dataset.topic === state.topic);
    });
    scrollDown();
  }

  function renderWelcome() {
    var w = el("div", "aic-welcome");
    w.innerHTML = "<h3>Hi! I'm your interview coach 👋</h3>" +
      "<p>Pick a topic and ask anything. I'll answer like an interviewer, with short code when it helps.</p>";
    var s = el("div", "aic-suggestions");
    (SUGGESTIONS[state.topic] || SUGGESTIONS.general).forEach(function (q) {
      var btn = el("button", "aic-suggestion");
      btn.type = "button";
      btn.textContent = q;
      btn.addEventListener("click", function () { send(q); });
      s.appendChild(btn);
    });
    w.appendChild(s);
    list.appendChild(w);
  }

  function scrollDown() { list.scrollTop = list.scrollHeight; }

  function setBusy(busy) {
    sendBtn.innerHTML = busy ? ICON.stop : ICON.send;
    sendBtn.setAttribute("aria-label", busy ? "Stop" : "Send");
    sendBtn.type = busy ? "button" : "submit";
  }

  // ---------- talking to the API ----------
  async function send(text) {
    text = (text || "").trim();
    if (!text || streaming) return;
    if (text.length > MAX_LEN) text = text.slice(0, MAX_LEN);

    if (!state.messages.length) list.innerHTML = "";
    var userMsg = { role: "user", text: text };
    state.messages.push(userMsg);
    paint(bubble("user"), userMsg);

    var answer = { role: "assistant", text: "" };
    var b = bubble("assistant");
    b.innerHTML = '<span class="aic-typing"><i></i><i></i><i></i></span>';
    scrollDown();
    input.value = "";
    autoGrow();

    streaming = new AbortController();
    setBusy(true);
    try {
      var res = await fetch("/api/ai/chat/stream", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ message: text, topic: state.topic, chatId: state.chatId }),
        signal: streaming.signal
      });
      if (!res.ok) throw new Error(res.status === 400 ? "That question couldn't be sent (max " + MAX_LEN + " characters)." :
                                   res.status === 401 ? "Your session expired. Please log in again." :
                                   "The AI service is unavailable right now.");
      var reader = res.body.getReader();
      var decoder = new TextDecoder();
      var pending = false;
      while (true) {
        var chunk = await reader.read();
        if (chunk.done) break;
        answer.text += decoder.decode(chunk.value, { stream: true });
        if (!pending) {             // repaint at most once per animation frame
          pending = true;
          requestAnimationFrame(function () { pending = false; paint(b, answer); scrollDown(); });
        }
      }
      answer.text += decoder.decode();
      if (!answer.text.trim()) answer.text = "_No answer received. Please try again._";
    } catch (e) {
      if (e.name === "AbortError") answer.text += (answer.text ? "\n\n" : "") + "_Stopped._";
      else { answer.text = ""; b.innerHTML = '<span class="aic-error"></span>'; b.firstChild.textContent = e.message; }
    } finally {
      streaming = null;
      setBusy(false);
    }
    if (answer.text) {
      state.messages.push(answer);
      paint(b, answer);
    } else {
      state.messages.pop();  // drop the unanswered question so history and server memory stay in step
    }
    save();
    scrollDown();
    input.focus();
  }

  function newChat() {
    if (streaming) streaming.abort();
    var oldId = state.chatId;
    fetch("/api/ai/chat?chatId=" + encodeURIComponent(oldId), { method: "DELETE" }).catch(function () {});
    state.messages = [];
    state.chatId = newChatId();
    save();
    renderAll();
    input.focus();
  }

  // ---------- open / close ----------
  function open() {
    panel.hidden = false;
    launcher.hidden = true;
    state.open = true;
    save();
    renderAll();
    placePanel();
    input.focus();
  }
  function close() {
    panel.hidden = true;
    launcher.hidden = false;
    state.open = false;
    save();
  }

  // ---------- dragging ----------
  function clamp(x, y) {
    var w = panel.offsetWidth, h = panel.offsetHeight;
    return {
      x: Math.min(Math.max(8, x), Math.max(8, window.innerWidth - w - 8)),
      y: Math.min(Math.max(8, y), Math.max(8, window.innerHeight - h - 8))
    };
  }
  function placePanel() {
    var p = state.pos || { x: window.innerWidth - panel.offsetWidth - 24, y: window.innerHeight - panel.offsetHeight - 24 };
    var c = clamp(p.x, p.y);
    panel.style.left = c.x + "px";
    panel.style.top = c.y + "px";
  }
  function isMobile() { return window.matchMedia("(max-width: 520px)").matches; }

  var drag = null;
  header.addEventListener("pointerdown", function (e) {
    if (e.button !== 0 || e.target.closest("button") || isMobile()) return;
    var r = panel.getBoundingClientRect();
    drag = { dx: e.clientX - r.left, dy: e.clientY - r.top };
    header.setPointerCapture(e.pointerId);
    panel.classList.add("aic-dragging");
  });
  header.addEventListener("pointermove", function (e) {
    if (!drag) return;
    var c = clamp(e.clientX - drag.dx, e.clientY - drag.dy);
    panel.style.left = c.x + "px";
    panel.style.top = c.y + "px";
  });
  function endDrag() {
    if (!drag) return;
    drag = null;
    panel.classList.remove("aic-dragging");
    state.pos = { x: parseInt(panel.style.left, 10), y: parseInt(panel.style.top, 10) };
    save();
  }
  header.addEventListener("pointerup", endDrag);
  header.addEventListener("pointercancel", endDrag);
  header.addEventListener("dblclick", function (e) {
    if (e.target.closest("button")) return;
    delete state.pos; save(); placePanel();
  });
  window.addEventListener("resize", function () { if (!panel.hidden) placePanel(); });

  // ---------- events ----------
  function autoGrow() {
    input.style.height = "auto";
    input.style.height = Math.min(input.scrollHeight, 120) + "px";
  }

  launcher.addEventListener("click", open);
  header.querySelector('[data-act="close"]').addEventListener("click", close);
  header.querySelector('[data-act="reset"]').addEventListener("click", newChat);

  topicsBar.addEventListener("click", function (e) {
    var chip = e.target.closest(".aic-chip");
    if (!chip) return;
    state.topic = chip.dataset.topic;
    save();
    renderAll();
  });

  form.addEventListener("submit", function (e) { e.preventDefault(); send(input.value); });
  sendBtn.addEventListener("click", function (e) {
    if (streaming) { e.preventDefault(); streaming.abort(); }
  });
  input.addEventListener("input", autoGrow);
  input.addEventListener("keydown", function (e) {
    if (e.key === "Enter" && !e.shiftKey && !e.isComposing) { e.preventDefault(); send(input.value); }
  });
  panel.addEventListener("keydown", function (e) { if (e.key === "Escape") close(); });

  list.addEventListener("click", function (e) {
    var btn = e.target.closest(".aic-copy");
    if (!btn) return;
    var code = btn.closest(".aic-code").querySelector("code").textContent;
    navigator.clipboard.writeText(code).then(function () {
      btn.textContent = "Copied!";
      setTimeout(function () { btn.textContent = "Copy"; }, 1500);
    });
  });

  // ---------- start ----------
  document.body.appendChild(launcher);
  document.body.appendChild(panel);
  if (state.open) open(); else { panel.hidden = true; launcher.hidden = false; }
})();
