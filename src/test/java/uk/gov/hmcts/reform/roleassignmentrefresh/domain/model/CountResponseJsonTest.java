package uk.gov.hmcts.reform.roleassignmentrefresh.domain.model;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import uk.gov.hmcts.reform.roleassignmentrefresh.helper.JacksonTestSupport;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CountResponseJsonTest {

    private final JsonMapper mapper = JacksonTestSupport.jsonMapper();

    @Test
    void deserializesUpperCamelCaseCountFixtures() throws Exception {
        CountResponse before = mapper.readValue(
                Files.readString(Paths.get("src/test/resources/countResponseBefore.json")),
                CountResponse.class);

        assertEquals(3, before.getOrgUserCountByJurisdiction().length);
        assertEquals("IA", before.getOrgUserCountByJurisdiction()[0].getJurisdiction());
        assertEquals("JUDICIAL", before.getOrgUserCountByJurisdiction()[0].getRoleCategory());
        assertEquals(BigInteger.valueOf(7), before.getOrgUserCountByJurisdiction()[0].getCount());
        assertNull(before.getOrgUserCountByJurisdiction()[2].getJurisdiction());

        assertEquals(8, before.getOrgUserCountByJurisdictionAndRoleName().length);
        assertEquals("judge", before.getOrgUserCountByJurisdictionAndRoleName()[0].getRoleName());
        assertEquals("hmcts-legal-operations",
                before.getOrgUserCountByJurisdictionAndRoleName()[7].getRoleName());

        CountResponse after = mapper.readValue(
                Files.readString(Paths.get("src/test/resources/countResponseAfter.json")),
                CountResponse.class);
        assertEquals(3, after.getOrgUserCountByJurisdiction().length);
        assertEquals(BigInteger.valueOf(8), after.getOrgUserCountByJurisdiction()[0].getCount());
        assertEquals("CIVIL", after.getOrgUserCountByJurisdiction()[2].getJurisdiction());
        assertEquals(8, after.getOrgUserCountByJurisdictionAndRoleName().length);
        assertEquals(BigInteger.valueOf(4),
                after.getOrgUserCountByJurisdictionAndRoleName()[7].getCount());
    }

    @Test
    void serializesUpperCamelCasePropertyNames() {
        CountResponse.CountData countData = new CountResponse.CountData(
                "IA", "JUDICIAL", "judge", BigInteger.valueOf(7));
        CountResponse response = new CountResponse(
                new CountResponse.CountData[]{countData},
                new CountResponse.CountData[]{countData});

        String json = mapper.writeValueAsString(response);

        assertTrue(json.contains("\"OrgUserCountByJurisdiction\""));
        assertTrue(json.contains("\"OrgUserCountByJurisdictionAndRoleName\""));
        assertFalse(json.contains("\"orgUserCountByJurisdiction\""));
        assertFalse(json.contains("\"orgUserCountByJurisdictionAndRoleName\""));
    }

    @Test
    void camelCasePayloadDoesNotBindUpperCamelCaseContract() {
        String camelCaseJson = """
                {
                  "orgUserCountByJurisdiction": [
                    {"jurisdiction": "IA", "roleCategory": "JUDICIAL", "count": 7}
                  ]
                }
                """;

        CountResponse response = mapper.readValue(camelCaseJson, CountResponse.class);

        assertNull(response.getOrgUserCountByJurisdiction());
        assertNull(response.getOrgUserCountByJurisdictionAndRoleName());
    }

    @Test
    void emptyObjectAndUnknownPropertiesKeepBoot3Behaviour() {
        CountResponse empty = mapper.readValue("{}", CountResponse.class);
        assertNull(empty.getOrgUserCountByJurisdiction());
        assertNull(empty.getOrgUserCountByJurisdictionAndRoleName());

        CountResponse withUnknown = mapper.readValue(
                "{\"OrgUserCountByJurisdiction\":[],\"extra\":true}",
                CountResponse.class);
        assertNotNull(withUnknown.getOrgUserCountByJurisdiction());
        assertEquals(0, withUnknown.getOrgUserCountByJurisdiction().length);
    }

    @Test
    void userRequestOmitsNullUserIds() {
        String json = mapper.writeValueAsString(UserRequest.builder().build());
        assertEquals("{}", json);

        String withUsers = mapper.writeValueAsString(
                UserRequest.builder().userIds(new String[]{"user-1"}).build());
        assertTrue(withUsers.contains("\"userIds\""));
        assertTrue(withUsers.contains("user-1"));
        assertFalse(withUsers.contains("UserIds"));
    }
}
