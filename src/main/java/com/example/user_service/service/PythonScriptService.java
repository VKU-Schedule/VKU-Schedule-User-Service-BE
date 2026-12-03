package com.example.user_service.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Delegates Python processing to the vku_data_processor microservice
 * instead of spawning a local Python process.
 *
 * Endpoints used:
 *   POST {dataProcessorUrl}/process/classes  → returns CSV text
 *   POST {dataProcessorUrl}/process/courses  → returns JSON text
 */
@Service
public class PythonScriptService {

    private static final String SCRIPT_CLASSES = "process_classes.py";
    private static final String SCRIPT_COURSE  = "process_course.py";

    @Value("${data.processor.url}")
    private String dataProcessorUrl;

    private final RestTemplate restTemplate;

    public PythonScriptService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /**
     * Send the uploaded file to the data-processor service.
     *
     * @param scriptName   "process_classes.py" or "process_course.py"
     * @param inputFile    path to the temp file already saved on disk
     * @param outputFile   path where the response body should be written
     * @return response body as String (CSV or JSON)
     */
    public String executeScript(String scriptName, String inputFile, String outputFile) throws Exception {
        String endpoint = resolveEndpoint(scriptName);

        byte[] fileBytes = Files.readAllBytes(Path.of(inputFile));
        String filename  = Path.of(inputFile).getFileName().toString();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new NamedByteArrayResource(fileBytes, filename));

        HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.exchange(
            endpoint, HttpMethod.POST, request, String.class
        );

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new RuntimeException("data-processor returned " + response.getStatusCode());
        }

        String result = response.getBody();
        Files.writeString(Path.of(outputFile), result);
        return result;
    }

    private String resolveEndpoint(String scriptName) {
        if (SCRIPT_CLASSES.equals(scriptName)) {
            return dataProcessorUrl + "/process/classes";
        } else if (SCRIPT_COURSE.equals(scriptName)) {
            return dataProcessorUrl + "/process/courses";
        }
        throw new IllegalArgumentException("Unknown script: " + scriptName);
    }

    // Spring's ByteArrayResource doesn't expose a filename by default — subclass to fix that.
    private static class NamedByteArrayResource extends ByteArrayResource {
        private final String filename;

        NamedByteArrayResource(byte[] byteArray, String filename) {
            super(byteArray);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }
}
