/*
 * Personal notes for every question on a tracker page (docs/ai/11-question-notes.md).
 *
 * Include once per page:  <script src="/notes/notes.js" data-tracker="java" defer></script>
 *
 * It finds each question's "My rating" row (.rating or .rating-row), adds a "Note" button,
 * and opens an editor under it on click. Notes are saved per user via /api/notes/{tracker}.
 * Pages re-render their cards (filters, ratings), so a MutationObserver re-attaches the
 * buttons and restores any open editor and unsaved draft.
 */
(function () {
  "use strict";
  const script = document.currentScript;
  const TRACKER = script && script.dataset.tracker;
  if (!TRACKER) return;

  const MAX = 5000;
  const notes = new Map();     // questionId -> { text, updatedAt }
  const open = new Set();      // questionIds whose editor is open
  const drafts = new Map();    // questionId -> unsaved text
  let loaded = false;

  const api = (method, path, body) => fetch("/api/notes/" + TRACKER + path, {
    method,
    headers: body ? { "Content-Type": "application/json" } : {},
    body: body ? JSON.stringify(body) : undefined
  });

  function questionId(row) {
    const host = row.dataset.noteId ? row : row.closest("[data-id]") || row;
    const id = Number(host.dataset.noteId || host.dataset.id);
    return Number.isInteger(id) && id > 0 ? id : null;
  }

  function el(tag, cls, text) {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }

  function when(iso) {
    const d = new Date(iso);
    return d.toLocaleDateString(undefined, { day: "numeric", month: "short" }) + ", " +
      d.toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
  }

  // ---------------------------------------------------------------- button
  function paintButton(btn, id) {
    const has = notes.has(id);
    btn.classList.toggle("has-note", has);
    btn.classList.toggle("is-open", open.has(id));
    btn.setAttribute("aria-expanded", open.has(id));
    btn.title = has ? "View or edit your note" : "Add a note";
    btn.textContent = "";
    btn.append(el("span", "note-ico", "✎"), document.createTextNode(has ? "Note" : "Add note"));
    if (has) btn.appendChild(el("span", "note-dot"));
  }

  function attach(row) {
    const id = questionId(row);
    if (!id || row.querySelector(":scope > .note-btn")) return;
    const btn = el("button", "note-btn");
    btn.type = "button";
    btn.dataset.noteFor = id;
    btn.addEventListener("click", e => {
      e.stopPropagation();
      e.preventDefault();
      if (open.has(id)) close(id); else openEditor(id);
    });
    row.appendChild(btn);
    paintButton(btn, id);
    if (open.has(id)) renderPanel(row, id);
  }

  function rowsFor(id) {
    return [...document.querySelectorAll(".note-btn")].filter(b => Number(b.dataset.noteFor) === id)
      .map(b => b.parentElement);
  }

  // ---------------------------------------------------------------- editor panel
  function openEditor(id) {
    open.add(id);
    rowsFor(id).forEach(row => { renderPanel(row, id); paintButton(row.querySelector(".note-btn"), id); });
    const ta = document.querySelector('.note-panel[data-note-for="' + id + '"] textarea');
    if (ta) { ta.focus(); ta.setSelectionRange(ta.value.length, ta.value.length); }
  }

  function close(id, keepDraft) {
    open.delete(id);
    if (!keepDraft) drafts.delete(id);
    document.querySelectorAll('.note-panel[data-note-for="' + id + '"]').forEach(p => p.remove());
    rowsFor(id).forEach(row => paintButton(row.querySelector(".note-btn"), id));
  }

  function renderPanel(row, id) {
    const next = row.nextElementSibling;
    if (next && next.classList.contains("note-panel")) next.remove();
    const note = notes.get(id);

    const panel = el("div", "note-panel");
    panel.dataset.noteFor = id;
    panel.classList.toggle("in-row-layout", row.classList.contains("rating-row"));
    ["click", "mousedown", "keydown", "keyup"].forEach(t => panel.addEventListener(t, e => e.stopPropagation()));

    const head = el("div", "note-head");
    head.append(el("b", null, "My note"),
      el("span", "note-meta", note ? "Last saved " + when(note.updatedAt) : "Only you can see this"));

    const ta = el("textarea");
    ta.maxLength = MAX;
    ta.rows = 4;
    ta.placeholder = "Write a short answer, key points, an example or a gotcha to remember…";
    ta.value = drafts.has(id) ? drafts.get(id) : (note ? note.text : "");
    const count = el("span", "note-count");
    const sync = () => {
      count.textContent = ta.value.length + " / " + MAX;
      drafts.set(id, ta.value);
      ta.style.height = "auto";
      ta.style.height = Math.min(ta.scrollHeight + 2, 420) + "px";
    };
    ta.addEventListener("input", sync);
    ta.addEventListener("keydown", e => {
      if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); save(id, ta.value, panel); }
      if (e.key === "Escape") { e.preventDefault(); close(id); }
    });

    const err = el("div", "note-err");
    const actions = el("div", "note-actions");
    const saveBtn = el("button", "note-save", "Save");
    saveBtn.type = "button";
    saveBtn.addEventListener("click", () => save(id, ta.value, panel));
    const cancel = el("button", "note-cancel", "Cancel");
    cancel.type = "button";
    cancel.addEventListener("click", () => close(id));
    actions.append(saveBtn, cancel);
    if (note) {
      const del = el("button", "note-delete", "Delete");
      del.type = "button";
      del.addEventListener("click", () => { if (confirm("Delete this note?")) remove(id, panel); });
      actions.appendChild(del);
    }
    actions.append(el("span", "note-hint", "Ctrl+Enter to save · Esc to close"), count);

    panel.append(head, ta, err, actions);
    row.after(panel);
    sync();
  }

  function busy(panel, on) {
    panel.querySelectorAll("button, textarea").forEach(n => n.disabled = on);
    panel.classList.toggle("busy", on);
  }

  async function save(id, text, panel) {
    busy(panel, true);
    try {
      const res = await api("PUT", "/" + id, { text });
      if (res.status === 204) notes.delete(id);
      else if (res.ok) { const n = await res.json(); notes.set(id, { text: n.text, updatedAt: n.updatedAt }); }
      else throw new Error(await message(res));
      close(id);
      flash(id, text.trim() ? "Saved ✓" : "Removed");
    } catch (e) {
      busy(panel, false);
      panel.querySelector(".note-err").textContent = e.message || "Could not save the note.";
    }
  }

  async function remove(id, panel) {
    busy(panel, true);
    try {
      const res = await api("DELETE", "/" + id);
      if (!res.ok) throw new Error(await message(res));
      notes.delete(id);
      close(id);
      flash(id, "Deleted");
    } catch (e) {
      busy(panel, false);
      panel.querySelector(".note-err").textContent = e.message || "Could not delete the note.";
    }
  }

  async function message(res) {
    try { const j = await res.json(); if (j.message) return j.message; } catch (e) {}
    return "Something went wrong (" + res.status + "). Your text is kept, try again.";
  }

  function flash(id, text) {
    rowsFor(id).forEach(row => {
      const btn = row.querySelector(".note-btn");
      const tip = el("span", "note-flash", text);
      btn.appendChild(tip);
      setTimeout(() => tip.remove(), 1600);
    });
  }

  // ---------------------------------------------------------------- wiring
  function scan() {
    if (!loaded) return;
    document.querySelectorAll(".rating, .rating-row").forEach(attach);
  }

  let pending = false;
  new MutationObserver(() => {
    if (pending) return;
    pending = true;
    requestAnimationFrame(() => { pending = false; scan(); });
  }).observe(document.body, { childList: true, subtree: true });

  api("GET", "")
    .then(r => r.ok ? r.json() : [])
    .then(list => list.forEach(n => notes.set(n.questionId, { text: n.text, updatedAt: n.updatedAt })))
    .catch(() => {})
    .finally(() => { loaded = true; scan(); });
})();
