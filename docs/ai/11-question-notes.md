# 11: Personal notes on every question

> Not an AI feature, but it's part of the same app and documented in the same 5-section format.

## What & why

Every question on **DSA, DBMS, Azure, Java, Docker / CI-CD and System Design** has a **✎ Add note** button next to "My rating".

```
 [✎ Add note]  → click → editor opens under the question
                          write a short answer / key points / gotcha
                          Save (Ctrl+Enter) · Cancel (Esc) · Delete
               → saved → editor hides, card returns to normal
 [✎ Note •]    → the dot means a note exists; click to view or edit it
```

- Notes are **stored in MySQL** (table `question_note`).
- Notes are **personal**: each logged-in user sees only their own. Ratings and progress are still shared.
- Notes stay **hidden** until you click the button.

## The code

| File | Role |
|---|---|
| `note/QuestionNote.java` | Entity. Unique on `(username, tracker, question_id)`, `TEXT` column |
| `note/QuestionNoteRepository.java` | Spring Data queries by user + tracker (+ question) |
| `note/NoteService.java` | Upsert, delete, list; validates that the tracker and question exist in the question bank |
| `note/NoteController.java` | REST API `/api/notes/{tracker}` |
| `static/notes/notes.js` + `notes.css` | One shared frontend used by all six pages |
| Each tracker page | `<script src="/notes/notes.js" data-tracker="java" defer>` (Java cards also got `data-id`) |

### API

| Method | URL | Result |
|---|---|---|
| `GET` | `/api/notes/java` | `[{questionId, text, updatedAt}]` for the logged-in user |
| `PUT` | `/api/notes/java/12` with `{"text": "..."}` | `200` + the note; **empty text deletes it** (`204`) |
| `DELETE` | `/api/notes/java/12` | `204` |

Rules: max 5000 characters (`400`), unknown tracker or question id (`404`), not logged in (`401`).

## How it works

### Backend
- **Upsert:** `findByUsernameAndTrackerAndQuestionId(...)` either updates the existing row or creates a new one. The unique constraint guarantees one note per user per question.
- **Ownership** comes from the JWT user (`@AuthenticationPrincipal`), never from the request body, so nobody can read or write another user's notes.
- **Integrity:** notes can only be attached to questions that exist in `questions/*.json` (`QuestionBankService`).

### Frontend (`notes.js`): one script for six different pages
The pages render cards differently, and several **re-render all cards** on every filter or rating click. Instead of editing six render functions:

1. The script finds every "My rating" row (`.rating` / `.rating-row`) and reads the question id from the row or its card (`data-id`).
2. It appends the Note button to the row and inserts the editor right after it.
3. A **`MutationObserver`** notices when a page re-renders and re-attaches the buttons. Open editors and **unsaved drafts** live in memory (`open`, `drafts`), so typing isn't lost if, for example, you click a rating star on the Java page while writing.
4. Clicks inside the editor call `stopPropagation()`, so writing a note never toggles the card or its answer.
5. Text is set with `textarea.value` and `textContent` only, so a note containing `<b>` or `{}` is shown as plain text (no XSS).

## How it was verified

- `NoteServiceTest` (6): create (trimmed), update, blank = delete, per-user scoping, unknown tracker/question → 404, works for all six trackers.
- `NoteControllerTest` (4): JSON shape, `200`/`204`, `400` for a 5001-character note or a bad tracker, delete.
- `AuthControllerTest`: `/api/notes/java` without login → `401`; the Java page includes the script.
- Headless Chrome on **all six pages** (108 + 11 + 38 + 156 + 69 + 43 questions): one button per question; open, type, save; the note is in the DB exactly as typed; reload → still marked and hidden; reopen → text shown; edit; Esc doesn't save; delete; the DB is clean afterwards; the Java draft survives a re-render; no JS errors.

## Try it

1. Open **Java**, click **✎ Add note** on any question, write a two-line answer and press **Ctrl+Enter**.
2. Refresh the page: the button shows **Note •**. Click it to edit.
3. Log in as another user: you won't see that note.
4. Clear the text and save: the note is deleted.

## Interview questions

- **How do you make an "upsert" in JPA?** Find by the natural key; update if present, else insert. Back it with a unique constraint so concurrent requests can't create duplicates.
- **Why take the user from the security context instead of the request?** The client can't be trusted to say who it is. Ownership must come from the authenticated principal.
- **How do you add a feature to many pages without editing each one?** One shared script, a stable DOM hook (`data-id`, a rating row) and a `MutationObserver` for dynamic re-renders.
- **How do you prevent XSS in user-generated text?** Never inject it as HTML. Use `textContent` / `value`, or escape it on output.
