# 01: Setup: Spring AI + Google Gemini

## What & why

**Spring AI** is Spring's framework for working with LLMs. It gives you one Java API (`ChatClient`) that works with many providers: Gemini, OpenAI, Anthropic, Ollama, Azure OpenAI and others. You pick the provider with a **starter dependency** and some **properties**, the same way you pick MySQL with `mysql-connector-j` and `spring.datasource.*`.

This app uses **Google Gemini** (`gemini-3.5-flash-lite`): a fast, low-cost model that is good for short interview answers.

## The code

### 1. Spring Boot upgrade (`pom.xml`)

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.5.16</version>   <!-- was 3.3.4 -->
</parent>
```

Spring AI **1.1.x** is built on Spring Boot **3.5**, so the app had to be upgraded first. (Spring AI 2.x needs Spring Boot 4.) After the upgrade, all existing tests still passed. Always run the tests after a framework upgrade, before adding new features.

### 2. Spring AI BOM (`pom.xml`)

```xml
<properties>
    <spring-ai.version>1.1.8</spring-ai.version>
</properties>

<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-bom</artifactId>
            <version>${spring-ai.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

A **BOM** (Bill of Materials) pins the versions of all `spring-ai-*` modules, so you never write a version on each one and they can't drift apart. It works like `spring-boot-starter-parent` does for Spring Boot modules.

### 3. The Gemini starter (`pom.xml`)

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-google-genai</artifactId>
</dependency>
```

This one starter brings in:

| Module | Gives you |
|---|---|
| `spring-ai-google-genai` | `GoogleGenAiChatModel`, which talks to the Gemini API |
| `spring-ai-autoconfigure-model-google-genai` | Creates the `ChatModel` bean from your properties |
| `spring-ai-autoconfigure-model-chat-client` | Creates a `ChatClient.Builder` bean you can inject |
| `spring-ai-autoconfigure-model-chat-memory` | Creates `ChatMemory` / `ChatMemoryRepository` beans (see note 03) |

### 4. Properties (`application.properties`)

```properties
spring.ai.google.genai.api-key=${GEMINI_API_KEY}
spring.ai.google.genai.chat.options.model=gemini-3.5-flash-lite
spring.ai.google.genai.chat.options.temperature=0.3
spring.ai.retry.max-attempts=2
app.ai.chat.memory-size=20
```

| Property | Meaning |
|---|---|
| `api-key` | Read from the `GEMINI_API_KEY` **environment variable**. Never hard-code or commit a key. |
| `model` | Which Gemini model to call. Change it here; no code change needed. |
| `temperature` | 0 gives consistent answers; higher values give more creative ones. 0.3 suits factual interview answers. |
| `spring.ai.retry.max-attempts` | Spring AI retries failed calls automatically. 2 means one retry, then fail fast. |
| `app.ai.chat.memory-size` | Our own property: how many messages the chat remembers (note 03) |

## How it works

At startup, Spring Boot auto-configuration sees the Gemini starter on the classpath and the `spring.ai.google.genai.*` properties. It then creates:

```
GoogleGenAiChatModel (ChatModel)  →  ChatClient.Builder  →  injected into InterviewChatService
```

## Try it

1. Create a free API key at https://aistudio.google.com/apikey
2. Set it before starting the app:
   ```powershell
   # PowerShell (current window only)
   $env:GEMINI_API_KEY = "your-key"
   mvn spring-boot:run
   ```
   ```bash
   # Git Bash
   export GEMINI_API_KEY=your-key
   mvn spring-boot:run
   ```
   In IntelliJ: **Run → Edit Configurations → Environment variables** → `GEMINI_API_KEY=your-key`.
3. Without a key the app still starts, and trackers and login work. The chat window shows "AI service is unavailable".
4. **Switching provider later** (for example to OpenAI): swap the starter for `spring-ai-starter-model-openai` and the properties for `spring.ai.openai.*`. The Java code doesn't change.

## Interview questions

- **What problem does Spring AI solve?** A portable API across LLM providers, plus prompt templates, memory, streaming, structured output, RAG, tool calling and observability, all in Spring style.
- **What is a BOM and why use it?** It keeps the versions of a family of libraries aligned.
- **How do you keep API keys safe?** Use environment variables or a secret store (Azure Key Vault, GitHub Secrets). Never put them in the repo or logs.
- **How would you switch from Gemini to OpenAI?** Change the dependency and properties; the code using `ChatClient` stays the same.
