package uk.gov.hmcts.reform.roleassignmentrefresh.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;
import uk.gov.hmcts.reform.idam.client.models.TokenResponse;
import uk.gov.hmcts.reform.roleassignmentrefresh.config.JacksonConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = ProductionJsonGoldenTest.JacksonSliceConfiguration.class)
@TestPropertySource(properties = "spring.jackson.default-property-inclusion=NON_NULL")
class ProductionJsonGoldenTest {

    @Autowired
    private JsonMapper jsonMapper;

    @Configuration
    @ImportAutoConfiguration(JacksonAutoConfiguration.class)
    @Import(JacksonConfiguration.class)
    static class JacksonSliceConfiguration {
    }

    @Test
    void deserializesRasCountFixturesWithUpperCamelCaseContract() throws Exception {
        CountResponse before = jsonMapper.readValue(readFixture("countResponseBefore.json"), CountResponse.class);

        assertEquals(3, before.getOrgUserCountByJurisdiction().length);
        assertEquals("IA", before.getOrgUserCountByJurisdiction()[0].getJurisdiction());
        assertEquals("JUDICIAL", before.getOrgUserCountByJurisdiction()[0].getRoleCategory());
        assertEquals(BigInteger.valueOf(7), before.getOrgUserCountByJurisdiction()[0].getCount());
        assertNull(before.getOrgUserCountByJurisdiction()[2].getJurisdiction());
        assertEquals("LEGAL_OPERATIONS", before.getOrgUserCountByJurisdiction()[2].getRoleCategory());
        assertEquals(BigInteger.valueOf(3), before.getOrgUserCountByJurisdiction()[2].getCount());

        assertEquals(8, before.getOrgUserCountByJurisdictionAndRoleName().length);
        assertEquals("judge", before.getOrgUserCountByJurisdictionAndRoleName()[0].getRoleName());
        assertEquals("hmcts-legal-operations",
                before.getOrgUserCountByJurisdictionAndRoleName()[7].getRoleName());
        assertNull(before.getOrgUserCountByJurisdictionAndRoleName()[7].getJurisdiction());

        CountResponse after = jsonMapper.readValue(readFixture("countResponseAfter.json"), CountResponse.class);
        assertEquals(3, after.getOrgUserCountByJurisdiction().length);
        assertEquals(BigInteger.valueOf(8), after.getOrgUserCountByJurisdiction()[0].getCount());
        assertEquals("CIVIL", after.getOrgUserCountByJurisdiction()[2].getJurisdiction());
        assertEquals(8, after.getOrgUserCountByJurisdictionAndRoleName().length);
        assertEquals(BigInteger.valueOf(4),
                after.getOrgUserCountByJurisdictionAndRoleName()[7].getCount());
    }

    @Test
    void serializesCountResponseWithUpperCamelCaseNames() {
        CountResponse.CountData countData = new CountResponse.CountData(
                "IA", "JUDICIAL", "judge", BigInteger.valueOf(7));
        CountResponse response = new CountResponse(
                new CountResponse.CountData[]{countData},
                new CountResponse.CountData[]{countData});

        String json = jsonMapper.writeValueAsString(response);

        assertTrue(json.contains("\"OrgUserCountByJurisdiction\""));
        assertTrue(json.contains("\"OrgUserCountByJurisdictionAndRoleName\""));
        assertFalse(json.contains("\"orgUserCountByJurisdiction\""));
        assertFalse(json.contains("\"orgUserCountByJurisdictionAndRoleName\""));
        assertTrue(json.contains("\"jurisdiction\":\"IA\""));
        assertTrue(json.contains("\"roleName\":\"judge\""));
        assertTrue(json.contains("\"count\":7"));
    }

    @Test
    void camelCaseRasPayloadDoesNotBindUpperCamelCaseContract() {
        String camelCaseJson = """
                {
                  "orgUserCountByJurisdiction": [
                    {"jurisdiction": "IA", "roleCategory": "JUDICIAL", "count": 7}
                  ]
                }
                """;

        CountResponse response = jsonMapper.readValue(camelCaseJson, CountResponse.class);

        assertNull(response.getOrgUserCountByJurisdiction());
        assertNull(response.getOrgUserCountByJurisdictionAndRoleName());
    }

    @Test
    void emptyObjectUnknownPropertiesAndEmptyBodyKeepExpectedBehaviour() {
        CountResponse empty = jsonMapper.readValue("{}", CountResponse.class);
        assertNull(empty.getOrgUserCountByJurisdiction());
        assertNull(empty.getOrgUserCountByJurisdictionAndRoleName());

        CountResponse withUnknown = jsonMapper.readValue(
                "{\"OrgUserCountByJurisdiction\":[],\"extra\":true}",
                CountResponse.class);
        assertNotNull(withUnknown.getOrgUserCountByJurisdiction());
        assertEquals(0, withUnknown.getOrgUserCountByJurisdiction().length);

        assertThrows(MismatchedInputException.class, () -> jsonMapper.readValue("", CountResponse.class));
    }

    @Test
    void serializesOrmUserRequestGoldenBodies() throws Exception {
        String emptyBody = jsonMapper.writeValueAsString(UserRequest.builder().build());
        assertEquals("{}", emptyBody);

        String withUsers = jsonMapper.writeValueAsString(
                UserRequest.builder().userIds(new String[]{"user-1", "user-2"}).build());
        assertEquals(readFixture("userRequestWithUserIds.json").trim(), withUsers);
        assertFalse(withUsers.contains("UserIds"));
    }

    @Test
    void deserializesIdamTokenResponseSnakeCaseContract() throws Exception {
        TokenResponse tokenResponse = jsonMapper.readValue(readFixture("tokenResponse.json"), TokenResponse.class);

        assertEquals("golden-access-token", tokenResponse.accessToken);
        assertEquals("28800", tokenResponse.expiresIn);
        assertEquals("golden-id-token", tokenResponse.idToken);
        assertEquals("golden-refresh-token", tokenResponse.refreshToken);
        assertEquals("openid profile roles", tokenResponse.scope);
        assertEquals("Bearer", tokenResponse.tokenType);
    }

    @Test
    void camelCaseIdamTokenPayloadDoesNotBindSnakeCaseContract() {
        TokenResponse tokenResponse = jsonMapper.readValue(
                "{\"accessToken\":\"abc\",\"tokenType\":\"Bearer\"}",
                TokenResponse.class);

        assertNull(tokenResponse.accessToken);
        assertNull(tokenResponse.tokenType);
    }

    private String readFixture(String name) throws IOException {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(name)) {
            assertNotNull(inputStream, "Missing fixture " + name);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
