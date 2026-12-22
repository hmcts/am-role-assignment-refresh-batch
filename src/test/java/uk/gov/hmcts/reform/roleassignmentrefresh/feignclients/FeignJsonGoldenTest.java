package uk.gov.hmcts.reform.roleassignmentrefresh.feignclients;

import com.sun.net.httpserver.HttpServer;
import feign.Feign;
import feign.Request;
import feign.Response;
import feign.codec.Decoder;
import feign.codec.Encoder;
import feign.optionals.OptionalDecoder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClientsConfiguration;
import org.springframework.cloud.openfeign.support.PageableSpringEncoder;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import uk.gov.hmcts.reform.idam.client.models.TokenResponse;
import uk.gov.hmcts.reform.roleassignmentrefresh.config.JacksonConfiguration;
import uk.gov.hmcts.reform.roleassignmentrefresh.domain.model.CountResponse;
import uk.gov.hmcts.reform.roleassignmentrefresh.domain.model.UserRequest;
import uk.gov.hmcts.reform.roleassignmentrefresh.domain.service.common.ORMFeignClient;
import uk.gov.hmcts.reform.roleassignmentrefresh.domain.service.common.RASFeignClient;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = FeignJsonGoldenTest.FeignJsonSliceConfiguration.class)
@TestPropertySource(properties = "spring.jackson.default-property-inclusion=NON_NULL")
class FeignJsonGoldenTest {

    @Autowired
    private Encoder encoder;

    @Autowired
    private Decoder decoder;

    @Configuration
    @ImportAutoConfiguration({
        JacksonAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class
    })
    @Import({
        JacksonConfiguration.class,
        FeignClientsConfiguration.class
    })
    static class FeignJsonSliceConfiguration {
    }

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> capturedOrmBody = new AtomicReference<>();
    private final AtomicReference<String> capturedOrmQuery = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        capturedOrmBody.set(null);
        capturedOrmQuery.set(null);
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/am/role-assignments/user-count", exchange -> {
            byte[] body = readFixture("countResponseBefore.json").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(HttpStatus.OK.value(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/am/role-mapping/refresh", exchange -> {
            capturedOrmQuery.set(exchange.getRequestURI().getQuery());
            capturedOrmBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(HttpStatus.ACCEPTED.value(), -1);
            exchange.close();
        });
        server.start();
        baseUrl = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void feignUsesSpringJacksonCodecs() {
        assertInstanceOf(PageableSpringEncoder.class, encoder);
        assertInstanceOf(OptionalDecoder.class, decoder);
    }

    @Test
    void rasFeignClientDecodesGoldenCountResponse() throws Exception {
        RASFeignClient rasFeignClient = Feign.builder()
                .contract(new SpringMvcContract())
                .encoder(encoder)
                .decoder(decoder)
                .target(RASFeignClient.class, baseUrl);

        ResponseEntity<CountResponse> response = rasFeignClient.getUserCounts();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        CountResponse body = response.getBody();
        assertNotNull(body);
        assertEquals(3, body.getOrgUserCountByJurisdiction().length);
        assertEquals("IA", body.getOrgUserCountByJurisdiction()[0].getJurisdiction());
        assertEquals(BigInteger.valueOf(7), body.getOrgUserCountByJurisdiction()[0].getCount());
        assertEquals(8, body.getOrgUserCountByJurisdictionAndRoleName().length);
        assertEquals("judge", body.getOrgUserCountByJurisdictionAndRoleName()[0].getRoleName());
    }

    @Test
    void ormFeignClientPostsGoldenUserRequestBody() {
        ORMFeignClient ormFeignClient = Feign.builder()
                .contract(new SpringMvcContract())
                .encoder(encoder)
                .decoder(decoder)
                .target(ORMFeignClient.class, baseUrl);

        ResponseEntity<Object> response = ormFeignClient.sendJobToRoleAssignmentBatchService(
                42L,
                UserRequest.builder().userIds(new String[]{"user-1", "user-2"}).build());

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertEquals("jobId=42", capturedOrmQuery.get());
        assertEquals("{\"userIds\":[\"user-1\",\"user-2\"]}", capturedOrmBody.get());
        assertFalse(capturedOrmBody.get().contains("UserIds"));
    }

    @Test
    void ormFeignClientOmitsNullUserIds() {
        ORMFeignClient ormFeignClient = Feign.builder()
                .contract(new SpringMvcContract())
                .encoder(encoder)
                .decoder(decoder)
                .target(ORMFeignClient.class, baseUrl);

        ormFeignClient.sendJobToRoleAssignmentBatchService(7L, UserRequest.builder().build());

        assertEquals("{}", capturedOrmBody.get());
    }

    @Test
    void springDecoderReadsIdamTokenResponseGoldenBody() throws Exception {
        byte[] body = readFixture("tokenResponse.json").getBytes(StandardCharsets.UTF_8);
        Map<String, Collection<String>> headers = Map.of(
                "Content-Type", Collections.singletonList("application/json"));
        Response response = Response.builder()
                .status(200)
                .reason("OK")
                .request(Request.create(
                        Request.HttpMethod.POST,
                        "http://localhost/o/token",
                        Collections.emptyMap(),
                        null,
                        StandardCharsets.UTF_8,
                        null))
                .headers(headers)
                .body(body)
                .build();

        TokenResponse tokenResponse = (TokenResponse) decoder.decode(response, TokenResponse.class);

        assertEquals("golden-access-token", tokenResponse.accessToken);
        assertEquals("Bearer", tokenResponse.tokenType);
        assertTrue(tokenResponse.scope.contains("openid"));
    }

    private String readFixture(String name) throws IOException {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(name)) {
            assertNotNull(inputStream, "Missing fixture " + name);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
