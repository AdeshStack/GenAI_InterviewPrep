package com.big4.dsatracker.question;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Loads the REAL question bank files, so a broken edit to any questions/*.json fails the build.
class QuestionBankServiceTest {

    private final QuestionBankService service = new QuestionBankService(new ObjectMapper());

    @Test
    void loadsAllSixBanksWithExpectedSizes() {
        Map<String, Integer> sizes = service.banks().stream()
                .collect(Collectors.toMap(QuestionBank::tracker, b -> b.questions().size()));

        assertThat(sizes).containsExactlyInAnyOrderEntriesOf(Map.of(
                "dsa", 108, "dbms", 11, "azure", 38, "java", 156, "docker", 69, "system-design", 43));
    }

    @Test
    void everyQuestionHasATitle_andTextTrackersHaveAnswers() {
        service.banks().forEach(bank -> bank.questions().forEach(q -> assertThat(q.title()).isNotBlank()));
        for (String tracker : new String[]{"dbms", "azure", "java", "docker", "system-design"}) {
            assertThat(service.bank(tracker).orElseThrow().questions()).allMatch(Question::hasAnswer);
        }
    }

    @Test
    void findsQuestionByTrackerAndId() {
        Question q = service.question("java", 1).orElseThrow();
        assertThat(q.title()).isEqualTo("HTTP vs HTTPS");
        assertThat(service.question("java", 99999)).isEmpty();
        assertThat(service.question("unknown", 1)).isEmpty();
    }

    @Test
    void htmlAnswersAreConvertedToPlainTextForPrompts() {
        Question html = service.bank("system-design").orElseThrow().questions().get(0);
        String text = QuestionBankService.answerAsPlainText(html);

        assertThat(html.answerFormat()).isEqualTo("html");
        assertThat(text).isNotBlank().doesNotContain("<p>", "</p>", "&amp;", "&lt;");
    }

    @Test
    void plainTextAnswersAreReturnedAsIs() {
        Question q = new Question(1, null, null, null, "T", "  List<String> stays  ", "text", null);
        assertThat(QuestionBankService.answerAsPlainText(q)).isEqualTo("List<String> stays");
    }

    @Test
    void htmlStripping_keepsLineBreaksAndDecodesEntities() {
        Question q = new Question(1, null, null, null, "T",
                "<p>Use <b>List&lt;String&gt;</b></p><ul><li>fast</li><li>safe</li></ul>", "html", null);
        assertThat(QuestionBankService.answerAsPlainText(q)).isEqualTo("Use List<String>\n- fast\n- safe");
    }

    @Test
    void duplicateIds_failAtStartup() {
        assertThatThrownBy(() -> new QuestionBankService(new ObjectMapper(),
                "classpath:question-fixtures/duplicate-ids/*.json"))
                .hasMessageContaining("Duplicate question id 1");
    }

    @Test
    void trackerMustMatchFileName() {
        assertThatThrownBy(() -> new QuestionBankService(new ObjectMapper(),
                "classpath:question-fixtures/wrong-tracker/*.json"))
                .hasMessageContaining("matching its file name");
    }
}
