package com.big4.dsatracker.question;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Uses the real QuestionBankService and the real JSON files. Login protection of
// /api/questions is covered by AuthControllerTest.
@WebMvcTest(QuestionController.class)
@Import(QuestionBankService.class)
@AutoConfigureMockMvc(addFilters = false)
class QuestionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void listsBanksWithCounts() throws Exception {
        mockMvc.perform(get("/api/questions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[?(@.tracker == 'docker')].count").value(69));
    }

    @Test
    void returnsWholeBank_inThePageFormat() throws Exception {
        mockMvc.perform(get("/api/questions/dsa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tracker").value("dsa"))
                .andExpect(jsonPath("$.questions", hasSize(108)))
                .andExpect(jsonPath("$.questions[0].title").value("Two Sum"))
                .andExpect(jsonPath("$.questions[0].level").value("Easy"))
                .andExpect(jsonPath("$.questions[0].link").value("https://leetcode.com/problems/two-sum/"))
                // unused fields are left out of the JSON
                .andExpect(jsonPath("$.questions[0].answer").doesNotExist());
    }

    @Test
    void returnsOneQuestion() throws Exception {
        mockMvc.perform(get("/api/questions/java/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("HTTP vs HTTPS"))
                .andExpect(jsonPath("$.answerFormat").value("text"));
    }

    @Test
    void unknownTrackerOrId_returns404() throws Exception {
        mockMvc.perform(get("/api/questions/cobol")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/questions/java/99999")).andExpect(status().isNotFound());
    }
}
