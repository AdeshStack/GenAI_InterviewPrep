# 12: AI-generated interview questions (RAG for generation)

## What & why

Interview Practice used to pick questions straight from the tab's question bank. Now **every test question is written by Gemini**:

- Your bank questions and answers are only the **reference**. The AI writes **new** questions on the same subjects (scenarios, trade-offs, "what happens if", debugging).
- Each AI question comes with its own **answer key**, which must agree with your notes.
- Recently asked questions are sent as **"do not repeat"**, so tests keep changing.
- In the test each question shows **✨ AI-generated** and **"Inspired by your note: …"**.

## The code

| File | Role |
|---|---|
| `practice/QuestionGenerator.java` | Calls Gemini and returns `List<GeneratedQuestion>` (structured output), then cleans the result |
| `prompts/question-generator.st` | System prompt: write *new* questions, match the difficulty, don't copy or repeat, write an answer key |
| `practice/PracticeService.start()` | Retrieves the reference notes and recent questions, calls the generator, stores the questions |
| `PracticeAnswer` | New columns: `aiGenerated`, `referenceAnswer` (answer key), `inspiredBy`; `questionId` = the note it came from |
| `PracticeAnswerRepository.findRecentTitles` | Last 60 questions asked to you on this topic |
| `PracticeService.referenceFor()` | Grading reference = AI answer key + your original note |
| `templates/practice.html` | "AI is writing your questions…" spinner, AI badge, "Inspired by" line |

## How it works

```
Start test (Java · High · 10)
   │
   │ RETRIEVE
   ├─ candidatesFor(bank, HIGH)            notes at the right level (DSA uses Easy/Medium/Hard)
   ├─ pickQuestions(…, count + 5)          15 notes, preferring ones not used for you before
   ├─ findRecentTitles(user, java, 60)     your last 60 questions on this topic
   │
   │ AUGMENT
   ├─ prompt = rules (question-generator.st) + 15 notes (title + 450-char answer) + "ALREADY ASKED" list
   │
   │ GENERATE (temperature 0.9 for variety, structured output)
   ├─ Gemini → {"questions":[{sourceId, question, category, referenceAnswer}, …]}
   │
   │ VALIDATE (never trust the model blindly)
   ├─ clean(): drop blanks, duplicates, copies of a note, copies of an already-asked question;
   │           fix an unknown sourceId; cap at the count asked for
   ▼
 Session saved with 10 AI questions. If the AI fails → 503 and NO session is created.
```

**Grading an AI question** uses two retrieved references:

```
Answer key:
- … (written by the AI when it created the question)

Related study note (Internal working of HashMap):
… (your own note from questions/java.json)
```

So the grade is grounded in **your** material, not only the model's memory.

### Design decisions

| Decision | Why |
|---|---|
| **Temperature 0.9** for generation, **0** for grading | Variety for questions; consistency for scores |
| Send **more notes than questions** (count + 5, max 20) | The AI can choose, so tests vary more |
| **450 characters per note**, max 60 "already asked" titles | Bounded prompt size and token cost |
| `sourceId` must be one of the notes we sent | Model output is validated, not trusted |
| Exact-duplicate filter in code (normalized text) | Cheap safety net; *semantic* de-duplication (embeddings) is Phase 3 |
| Notes and the user message built as a **plain string** | Notes contain code with `{ }`, which would break template rendering |
| Old tests (bank questions) keep working | `aiGenerated = false` rows still grade against the bank answer |

## How it was verified

- `QuestionGeneratorTest`: **real `ChatClient` + template + structured output against a stub `ChatModel`**. It checks that JSON is parsed; the prompt contains the topic, count, notes (braces intact) and the already-asked list; and copies, duplicates, already-asked and blank questions are dropped, an unknown `sourceId` is fixed and the count is capped. Empty, invalid or failed responses become `AiServiceException`.
- `PracticeServiceTest`: questions come from the generator, with count + 5 reference notes and recent titles passed in; all items are `aiGenerated` with `inspiredBy`; AI down means no session is saved; grading gets **answer key + study note**; DSA difficulty still controls which notes are used.
- Browser test (no Gemini key here): Start shows *"AI is writing your questions…"* and then a friendly *"couldn't write your questions"* message; no half-created session; old reports still open; with a faked AI response, the badge and "Inspired by" line show.
- **Not verified:** the quality of real Gemini questions. Set `GEMINI_API_KEY` and try it.

## Try it

1. Set `GEMINI_API_KEY`, open **Interview Practice**, choose Java · High · 5.
2. The questions should be new (not copies of your Java tab) and say which note inspired them.
3. Start another Java test: you get different questions.
4. Answer one and check the feedback: it should match your notes.

## Interview questions

- **How do you use RAG to *generate* content, not just answer questions?** Retrieve relevant source material, put it in the prompt as grounding, ask for new content that must agree with it, then validate the output.
- **Why validate structured output after `.entity()`?** The JSON can be valid but the content still wrong (duplicates, made-up ids, too many items). Business rules belong in code.
- **How do you get variety without losing accuracy?** Higher temperature plus random reference sampling for creativity, with an answer key tied to the notes and a temperature-0 grader for accuracy.
- **How would you stop near-duplicate questions?** Embed each question and reject new ones whose cosine similarity to past ones is above a threshold (Phase 3).
