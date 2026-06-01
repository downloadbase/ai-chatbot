package com.example.aiassistant.app.service;

import com.example.aiassistant.app.model.NotesRequest;
import com.example.aiassistant.app.model.NotesResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.aiassistant.app.model.HfChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);
    private final RestTemplate restTemplate;

    public AiService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @Value("${hf.api.key}")
    private String apiKey;

    @Value("${hf.api.url}")
    private String apiUrl;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public NotesResponse generateNotes(NotesRequest request) {

        if (request == null || request.getInput() == null || request.getInput().trim().isEmpty()) {
            return new NotesResponse("Please provide some input.");
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(apiKey);
            headers.setContentType(MediaType.APPLICATION_JSON);

            String model = "Qwen/Qwen2.5-7B-Instruct";

            String jsonBody = """
            {
              "model": "%s",
              "messages": [
                {
                  "role": "system",
                  "content": "You are a helpful AI assistant. Always answer in clear and natural English language only. Do not use Chinese, Hindi, or any other language."
                },
                {
                  "role": "user",
                  "content": "%s"
                }
              ],
              "temperature": 0.7,
              "max_tokens": 800,
              "stream": false
            }
            """.formatted(model, request.getInput().replace("\"", "\\\""));

            HttpEntity<String> entity = new HttpEntity<>(jsonBody, headers);

            ResponseEntity<String> responseEntity = restTemplate.exchange(
                    apiUrl,
                    HttpMethod.POST,
                    entity,
                    String.class
            );

            String rawJson = responseEntity.getBody();

            // Parse with HfChatResponse (the class you already created)
            HfChatResponse hfResponse = objectMapper.readValue(rawJson, HfChatResponse.class);

            String content = "No content received.";
            if (hfResponse.getChoices() != null && !hfResponse.getChoices().isEmpty()) {
                var msg = hfResponse.getChoices().get(0).getMessage();
                if (msg != null && msg.getContent() != null) {
                    content = msg.getContent().trim();
                }
            }

            return new NotesResponse(content);

        } catch (HttpClientErrorException.Unauthorized e) {
            // ✅ SPECIFIC HANDLER FOR 401 ERROR
            log.error("Authentication failed (401): Invalid or missing Hugging Face API key", e);
            return new NotesResponse("Authentication Error: Invalid API key. Please check your hf.api.key configuration in application.properties");

        } catch (HttpClientErrorException.Forbidden e) {
            // Handle 403 Forbidden
            log.error("Access forbidden (403): API key lacks permissions", e);
            return new NotesResponse("Access Error: API key doesn't have permission to access this model");

        } catch (HttpClientErrorException.TooManyRequests e) {
            // Handle 429 Rate limiting
            log.error("Rate limit exceeded (429)", e);
            return new NotesResponse("Rate Limit Error: Too many requests. Please try again later.");

        } catch (HttpClientErrorException e) {
            // Handle other 4xx errors
            log.error("Client error: {} - {}", e.getStatusCode(), e.getResponseBodyAsString(), e);
            return new NotesResponse("Client Error (" + e.getStatusCode() + "): " + e.getMessage());

        } catch (Exception e) {
            // Handle all other errors
            log.error("Unexpected error while generating notes", e);
            return new NotesResponse("Error: " + e.getMessage());
        }
    }
}