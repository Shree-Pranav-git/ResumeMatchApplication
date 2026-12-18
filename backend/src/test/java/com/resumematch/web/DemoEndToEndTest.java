package com.resumematch.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * End to end through the HTTP API with the offline demo models: upload the sample Word resume,
 * parse the sample job posting, match, then delete. Uses MockMvc, so no network socket is opened.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoEndToEndTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JsonMapper json;

    @Test
    void uploadParseMatchDelete() throws Exception {
        byte[] docx;
        try (InputStream in = getClass().getResourceAsStream("/sample-resume.docx")) {
            docx = in.readAllBytes();
        }
        String jobText;
        try (InputStream in = getClass().getResourceAsStream("/sample-job.txt")) {
            jobText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        // 1. Upload: Tika → demo LLM (bad date first, repaired on attempt 2) → grounding → store + index
        String uploaded = mvc.perform(multipart("/api/resumes")
                        .file(new MockMultipartFile("file", "sample-resume.docx", "application/octet-stream", docx)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.repairedProblems[0]").value(org.hamcrest.Matchers.containsString("startDate")))
                .andExpect(jsonPath("$.resume.experiences[0].startDate").value("2022-03"))
                .andExpect(jsonPath("$.warnings").isEmpty())
                .andReturn().getResponse().getContentAsString();
        String resumeId = json.readTree(uploaded).get("id").asString();

        // 2. Parse the job posting
        String parsed = mvc.perform(post("/api/jobs/parse").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("text", jobText))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job.requirements.length()").value(10))
                .andReturn().getResponse().getContentAsString();
        JsonNode job = json.readTree(parsed).get("job");

        // 3. Match
        String report = mvc.perform(post("/api/match").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("resumeId", resumeId, "job", job))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode r = json.readTree(report);
        System.out.println("MATCH REPORT:\n" + json.writerWithDefaultPrettyPrinter().writeValueAsString(r));

        assertThat(r.get("score").asInt()).isBetween(40, 95);
        assertThat(r.get("missingSkills").toString()).contains("Kubernetes");
        JsonNode llm = r.get("requirements").get(4);   // "calls the OpenAI API" counts as LLM experience
        assertThat(llm.get("status").asString()).isEqualTo("MATCHED");
        assertThat(r.get("highlights").get(0).toString() + r.get("highlights").get(1).toString()).contains("Spring Boot");
        JsonNode springBoot = r.get("requirements").get(1);
        assertThat(springBoot.get("status").asString()).isEqualTo("MATCHED");
        assertThat(springBoot.get("evidence").get(0).get("text").asString()).contains("Spring Boot");

        // 4. Tailor: the demo model's first answer invents Kubernetes / 40% / Fortune 500; the guard rejects it
        String tailoredBody = mvc.perform(post("/api/tailor").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("resumeId", resumeId, "job", job))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.fallback").value(false))
                .andReturn().getResponse().getContentAsString();
        JsonNode tailorResult = json.readTree(tailoredBody);
        String rejected = tailorResult.get("rejectedProblems").get(0).asString();
        assertThat(rejected).contains("Kubernetes").contains("[40]").contains("Fortune");
        assertThat(tailorResult.get("tailored").toString()).doesNotContain("Kubernetes").doesNotContain("Fortune");
        JsonNode tailored = tailorResult.get("tailored");

        // 5. Export Word and PDF (name/contact only used for the file)
        Map<String, Object> exportBody = Map.of("resumeId", resumeId, "tailored", tailored,
                "name", "Jordan Avery", "contactLine", "jordan.avery@example.com");
        byte[] docxOut = mvc.perform(post("/api/tailor/export/docx").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(exportBody)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Disposition", org.hamcrest.Matchers.containsString("tailored-resume.docx")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(com.resumematch.tailor.ResumeExporterTest.readBack(docxOut, "x.docx")).contains("Jordan Avery", "Brightline Payments");
        byte[] pdfOut = mvc.perform(post("/api/tailor/export/pdf").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(exportBody)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdfOut, 0, 5)).isEqualTo("%PDF-");

        // 6. A tampered export (skill added on the client) is refused
        String tampered = json.writeValueAsString(Map.of("resumeId", resumeId,
                "tailored", json.readTree(tailored.toString().replace("\"Docker\"", "\"Kubernetes\""))));
        mvc.perform(post("/api/tailor/export/pdf").contentType(MediaType.APPLICATION_JSON).content(tampered))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.problems[0]").value(org.hamcrest.Matchers.containsString("Kubernetes")));

        // 7. Delete: the resume is gone afterwards
        mvc.perform(delete("/api/resumes/" + resumeId)).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
        mvc.perform(get("/api/resumes/" + resumeId)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsNonResumeFiles() throws Exception {
        mvc.perform(multipart("/api/resumes").file(new MockMultipartFile("file", "x.png", "image/png", new byte[] {1, 2})))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PDF or Word")));
    }
}
