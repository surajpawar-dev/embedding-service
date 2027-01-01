package com.suraj.groundly.embedding.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.suraj.groundly.embedding.config.DocumentServiceProperties;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class DocumentProcessingAccessAdapterTest {

    private static final UUID SHARED = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID HIDDEN = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private final RestTemplate restTemplate = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
    private final DocumentProcessingAccessAdapter adapter =
            new DocumentProcessingAccessAdapter(
                    restTemplate,
                    new DocumentServiceProperties(
                            "http://processing",
                            200,
                            Duration.ofSeconds(5),
                            "/documents/{documentId}",
                            "/documents/{documentId}/chunks",
                            "http://processing/documents/readable"));

    @Test
    void thePersonsOwnTokenAsksWhichDocumentsTheyMayRead() {
        server.expect(requestTo("http://processing/documents/readable"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer person-token"))
                .andExpect(
                        content().json("{\"documentIds\":[\"" + SHARED + "\",\"" + HIDDEN + "\"]}"))
                .andRespond(
                        withSuccess(
                                "{\"documentIds\":[\"" + SHARED + "\"]}",
                                MediaType.APPLICATION_JSON));

        assertThat(adapter.readableDocuments(List.of(SHARED, HIDDEN), "person-token"))
                .containsExactly(SHARED);
        server.verify();
    }

    @Test
    void whenTheCheckFailsOnlyTheCallersOwnDocumentsAreSearched() {
        server.expect(requestTo("http://processing/documents/readable"))
                .andRespond(withServerError());

        assertThat(adapter.readableDocuments(List.of(SHARED), "person-token")).isEmpty();
    }

    @Test
    void noDocumentsNeedNoCheck() {
        assertThat(adapter.readableDocuments(List.of(), "person-token")).isEmpty();
        server.verify();
    }

    @Test
    void withoutTheProcessingServiceNothingIsShared() {
        assertThat(new LocalDocumentAccessAdapter().readableDocuments(List.of(SHARED), "t"))
                .isEmpty();
    }
}
