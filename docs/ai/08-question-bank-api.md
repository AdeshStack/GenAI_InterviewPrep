# 08: Question bank API (Phase 1 of Interview Practice)

## What & why

Before this change, every question lived **inside an HTML page**:

| Page | How questions were stored |
|---|---|
| DBMS, Azure, Java, System Design | a huge `const DATA = [...]` JavaScript line in the template |
| DSA (108), Docker (69) | hundreds of hand-written `<article class="card">` HTML blocks |

The browser could read them, but **the server couldn't**. Every AI feature in the plan needs the server to read the questions:
- **Interview Practice:** pick 10 questions by topic, and grade your answer against the **reference answer**
- **RAG:** embed the questions and answers into a vector store
- **Tool calling:** "what should I revise?" needs to know what the questions are

So this phase moves all 425 questions into **one source of truth on the server**, and the pages now load them through an API.

## The code

### 1. Question bank files: `src/main/resources/questions/*.json`

```
questions/
├── azure.json           38 questions
├── dbms.json            11
├── docker.json          69
├── dsa.json            108
├── java.json           156
└── system-design.json   43
```

One normalized format for every tracker:

```json
{
  "tracker": "java",
  "label": "Java",
  "questions": [
    { "id": 1, "category": "Java Core & JVM", "title": "HTTP vs HTTPS",
      "answer": "HTTP is the protocol ...", "answerFormat": "text" }
  ]
}
```

| Field | Notes |
|---|---|
| `id` | **Never change it.** Saved progress (`TrackerProgress.itemId`) points to it. |
| `number` | Display number when it differs from `id` (DBMS, Azure) |
| `category`, `level` | For filters. `level` is DSA only for now; Phase 3 adds AI-labelled difficulty. |
| `title` | The question |
| `answer` + `answerFormat` | The reference answer, as `"text"` (DBMS, Azure, Java) or `"html"` (Docker, System Design). DSA has none, just a `link`. |

**To add or edit a question now:** edit the JSON file and restart. No HTML changes.

### 2. Loading and validating: `question/QuestionBankService.java`

```java
@Autowired
public QuestionBankService(ObjectMapper objectMapper) {
    this(objectMapper, "classpath:questions/*.json");
}
```

- `PathMatchingResourcePatternResolver` finds every `questions/*.json` on the classpath. It works both from your IDE and inside the packaged JAR.
- Jackson maps each file into Java **records** (`QuestionBank`, `Question`).
- **Fail fast:** startup stops if a file's `tracker` doesn't match its file name, an id is duplicated, or a title is empty. A duplicate id would silently corrupt saved progress, so it's better to crash at startup than to corrupt data.
- Banks are loaded **once** and kept in an unmodifiable map. They're read-only and small, so there's no database table and no repeated file reads.

**Ready for the AI phases:**

```java
public static String answerAsPlainText(Question q)
```

This turns HTML answers into clean text (tags stripped, entities decoded, list items become `- `) so prompts don't waste tokens on markup.

### 3. API: `question/QuestionController.java`

| Endpoint | Returns |
|---|---|
| `GET /api/questions` | `[{tracker, label, count}]` |
| `GET /api/questions/{tracker}` | The whole bank (what the pages use) |
| `GET /api/questions/{tracker}/{id}` | One question (404 if unknown) |

Login is required, like every `/api/**` endpoint. `@JsonInclude(NON_NULL)` on `Question` leaves out fields a tracker doesn't use (e.g. DSA has no `answer`).

### 4. Pages: render from the API

**DATA pages** (DBMS, Azure, Java, System Design): the inline data became `let DATA = []` plus a loader that maps the JSON back to the field names the page already used, so the rest of the page code is unchanged:

```js
async function loadQuestions() {
  const res = await fetch("/api/questions/" + TRACKER);
  const bank = await res.json();
  DATA = bank.questions.map(q => ({ id: q.id, cat: q.category, q: q.title, a: q.answer }));  // java.html
}
loadQuestions().then(loadState);   // questions first, then saved progress
```

**Card pages** (DSA, Docker): a `cardHtml(q)` template produces **exactly** the markup that used to be hard-coded. Event listeners are bound after the cards exist (`bindCards()`):

```js
loadQuestions().then(() => { bindCards(); return loadState(); });
```

Titles and categories go through `escHtml()`. Answer HTML is inserted as-is because it is trusted content from our own JSON files, never from users or the AI.

## How the migration was done safely

A one-off Node script pulled the data out of the six templates and **verified it before writing anything**:

| Check | Result |
|---|---|
| DSA: the 108 cards regenerated from JSON vs. the original HTML | **identical, byte for byte** |
| Docker: the 69 cards regenerated vs. original | **identical** |
| DBMS / Azure / Java / System Design: JSON mapped back to the page's `DATA` vs. original | **identical** |
| Ids unique and integer in every bank | ✅ |

Then, in **headless Chrome** (logged in), every page loaded with the expected number of questions and no script errors, and clicking "Solved" on a generated DSA card saved to the server.

General lesson: **when you migrate data, prove the round trip is lossless before you delete the old copy.**

## Try it

```bash
curl -b cookies.txt http://localhost:8094/api/questions
curl -b cookies.txt http://localhost:8094/api/questions/dbms/1
```

- Add a test question to `questions/dbms.json` with a new id, restart, and it appears on the DBMS page.
- Give two questions the same id and restart: startup fails with `Duplicate question id`.

## Tests

| Test | Checks |
|---|---|
| `QuestionBankServiceTest` | Loads the **real** JSON files: 6 banks with the exact sizes, titles present, lookups, HTML-to-text conversion, duplicate-id and wrong-tracker files fail |
| `QuestionControllerTest` | API contract, NON_NULL fields, 404s |
| `AuthControllerTest` | `/api/questions/**` needs login (401) |

Because the service test reads the real files, **a broken edit to any question JSON fails `mvn test`**.

## Interview questions

- **Why move static data out of HTML?** A single source of truth that both the UI and backend features (AI, search) can use; easier editing; smaller pages.
- **JSON files vs. a database table for this data?** It's read-only and versioned with the code, so JSON files are simpler: changes go through code review in git. Use a DB when users edit the data at runtime (like Misc questions).
- **How did you make sure the migration lost nothing?** Automated round-trip comparison before writing, plus a browser smoke test after.
- **What is "fail fast" and why use it at startup?** Detect invalid configuration or data immediately at boot, instead of corrupting data or failing later in production.

## Next phase

**Phase 2: Interview Practice tab.** Pick a topic and difficulty, get 10 questions from these banks, answer them, have AI grade each answer against `answerAsPlainText(question)` as the reference, get a report, and save incorrect answers to Misc.
