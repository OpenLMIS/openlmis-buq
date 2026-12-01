/*
 * This program is part of the OpenLMIS logistics management information system platform software.
 * Copyright © 2017 VillageReach
 *
 * This program is free software: you can redistribute it and/or modify it under the terms
 * of the GNU Affero General Public License as published by the Free Software Foundation, either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Affero General Public License for more details. You should have received a copy of
 * the GNU Affero General Public License along with this program. If not, see
 * http://www.gnu.org/licenses.  For additional information contact info@OpenLMIS.org.
 */

package org.openlmis.buq.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit.WireMockRule;
import com.jayway.restassured.RestAssured;
import com.jayway.restassured.config.ObjectMapperConfig;
import com.jayway.restassured.config.RestAssuredConfig;
import guru.nidi.ramltester.RamlDefinition;
import guru.nidi.ramltester.RamlLoaders;
import guru.nidi.ramltester.restassured.RestAssuredClient;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.PostConstruct;
import org.apache.commons.lang3.tuple.Pair;
import org.javers.core.Javers;
import org.junit.Rule;
import org.junit.runner.RunWith;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.openlmis.buq.domain.BaseEntity;
import org.openlmis.buq.domain.buq.BottomUpQuantification;
import org.openlmis.buq.exception.PermissionMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.RemarkRepository;
import org.openlmis.buq.repository.buq.BottomUpQuantificationRepository;
import org.openlmis.buq.repository.forecasting.ForecastRepository;
import org.openlmis.buq.repository.forecasting.ForecastingSettingRepository;
import org.openlmis.buq.repository.forecasting.PopulationSegmentRepository;
import org.openlmis.buq.repository.forecasting.SupplyRatioRepository;
import org.openlmis.buq.repository.productgroup.ProductGroupRepository;
import org.openlmis.buq.repository.sourceoffund.SourceOfFundRepository;
import org.openlmis.buq.service.buq.BottomUpQuantificationDtoBuilder;
import org.openlmis.buq.service.buq.BottomUpQuantificationService;
import org.openlmis.buq.service.forecasting.ForecastService;
import org.openlmis.buq.service.forecasting.ForecastingSettingService;
import org.openlmis.buq.service.forecasting.SupplyRatioService;
import org.openlmis.buq.service.referencedata.ProgramReferenceDataService;
import org.openlmis.buq.service.role.PermissionService;
import org.openlmis.buq.util.Message;
import org.openlmis.buq.util.Pagination;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit4.SpringRunner;

@RunWith(SpringRunner.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "test-run"})
@SuppressWarnings({"PMD.TooManyMethods"})
public abstract class BaseWebIntegrationTest {

  private static final String USER_ACCESS_TOKEN = "418c89c5-7f21-4cd1-a63a-38c47892b0fe";
  private static final String USER_ACCESS_TOKEN_HEADER = "Bearer " + USER_ACCESS_TOKEN;
  private static final String CLIENT_ACCESS_TOKEN = "6d6896a5-e94c-4183-839d-911bc63174ff";
  private static final String CLIENT_ACCESS_TOKEN_HEADER = "Bearer " + CLIENT_ACCESS_TOKEN;

  public static final String RAML_ASSERT_MESSAGE =
          "HTTP request/response should match RAML definition.";

  public static final String MESSAGE_KEY = "messageKey";
  public static final String ID = "id";

  public RestAssuredClient restAssured;

  private static final RamlDefinition ramlDefinition =
      RamlLoaders.fromClasspath().load("api-definition-raml.yaml").ignoringXheaders();

  private static final String MOCK_USER_CHECK_RESULT = "{\n"
      + "  \"aud\": [\n"
      + "    \"buq\"\n"
      + "  ],\n"
      + "  \"user_name\": \"admin\",\n"
      + "  \"referenceDataUserId\": \"35316636-6264-6331-2d34-3933322d3462\",\n"
      + "  \"scope\": [\"read\", \"write\"],\n"
      + "  \"exp\": 1474500343,\n"
      + "  \"authorities\": [\"USER\", \"ADMIN\"],\n"
      + "  \"client_id\": \"user-client\"\n"
      + "}";

  private static final String MOCK_CLIENT_CHECK_RESULT = "{\n"
      + "  \"aud\": [\n"
      + "    \"buq\"\n"
      + "  ],\n"
      + "  \"scope\": [\"read\", \"write\"],\n"
      + "  \"exp\": 1474500343,\n"
      + "  \"authorities\": [\"TRUSTED_CLIENT\"],\n"
      + "  \"client_id\": \"trusted-client\"\n"
      + "}";

  public Pageable pageable = PageRequest.of(Pagination.DEFAULT_PAGE_NUMBER, 2000);

  @Value("${service.url}")
  private String baseUri;

  @Rule
  public WireMockRule wireMockRule = new WireMockRule(80);

  @LocalServerPort
  private int randomPort;

  @SpyBean
  protected PermissionService permissionService;

  @Autowired
  private ObjectMapper objectMapper;

  @SpyBean(name = "javersProvider")
  public Javers javers;

  @MockBean
  public SourceOfFundRepository sourceOfFundRepository;

  @MockBean
  public BottomUpQuantificationRepository bottomUpQuantificationRepository;

  @MockBean
  public BottomUpQuantificationService bottomUpQuantificationService;

  @MockBean
  public ProgramReferenceDataService programReferenceDataService;

  @MockBean
  public RemarkRepository remarkRepository;

  @MockBean
  public BottomUpQuantificationDtoBuilder bottomUpQuantificationDtoBuilder;

  @MockBean
  public ProductGroupRepository productGroupRepository;

  @MockBean
  public PopulationSegmentRepository populationSegmentRepository;

  @MockBean
  public ForecastingSettingRepository forecastingSettingRepository;

  @MockBean
  public SupplyRatioRepository supplyRatioRepository;

  @MockBean
  public ForecastingSettingService forecastingSettingService;

  @MockBean
  public SupplyRatioService supplyRatioService;

  @MockBean
  public ForecastService forecastService;

  @MockBean
  public ForecastRepository forecastRepository;

  /**
   * Constructor for test.
   */
  public BaseWebIntegrationTest() {

    // This mocks the auth check to always return valid admin credentials.
    wireMockRule.stubFor(post(urlEqualTo("/api/oauth/check_token"))
        .withRequestBody(equalTo("token=" + USER_ACCESS_TOKEN))
        .willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(MOCK_USER_CHECK_RESULT)));

    // This mocks the auth check to always return valid trusted client credentials.
    wireMockRule.stubFor(post(urlEqualTo("/api/oauth/check_token"))
        .withRequestBody(equalTo("token=" + CLIENT_ACCESS_TOKEN))
        .willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(MOCK_CLIENT_CHECK_RESULT)));

    // This mocks the call to auth to post to an auth user.
    wireMockRule.stubFor(post(urlPathEqualTo("/api/users/auth"))
        .willReturn(aResponse()
            .withStatus(200)));

    // This mocks the call to notification to post a notification.
    wireMockRule.stubFor(post(urlPathEqualTo("/api/notification"))
        .willReturn(aResponse()
            .withStatus(200)));
  }

  /**
   * Initialize the REST Assured client. Done here and not in the constructor, so that randomPort is
   * available.
   */
  @PostConstruct
  public void init() {
    RestAssured.baseURI = baseUri;
    RestAssured.port = randomPort;
    RestAssured.config = RestAssuredConfig.config().objectMapperConfig(
        new ObjectMapperConfig().jackson2ObjectMapperFactory((clazz, charset) -> objectMapper)
    );
    RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    restAssured = ramlDefinition.createRestAssured();
  }

  /**
   * Get a user access token. An arbitrary UUID string is returned and the tests assume it is a
   * valid one for an admin user.
   *
   * @return an access token
   */
  public String getTokenHeader() {
    return USER_ACCESS_TOKEN_HEADER;
  }

  /**
   * Get a trusted client access token. An arbitrary UUID string is returned and the tests assume it
   * is a valid one for a trusted client. This is for service-to-service communication.
   *
   * @return an access token
   */
  public String getClientTokenHeader() {
    return CLIENT_ACCESS_TOKEN_HEADER;
  }

  protected void mockUserHasRight(String rightName) {
    doNothing().when(permissionService).hasPermission(rightName);
  }

  protected void mockUserHasRight(String rightName, UUID programId, UUID facilityId) {
    doNothing().when(permissionService).hasPermission(rightName, programId, facilityId);
  }

  protected void mockUserHasAtLeastOneOfFollowingRights(List<String> rightNames) {
    doNothing().when(permissionService).hasAtLeastOnePermission(rightNames);
  }

  protected void mockUserHasAtLeastOneOfFollowingRights(List<String> rightNames,
      UUID programId, UUID facilityId) {
    doNothing().when(permissionService)
        .hasAtLeastOnePermission(rightNames, programId, facilityId);
  }

  protected void mockUserHasRightAtSupervisoryNode(List<String> rightNames, UUID programId,
      UUID supervisoryNodeId) {
    doNothing().when(permissionService)
        .hasPermissionForSupervisoryNode(rightNames, programId, supervisoryNodeId);
  }

  protected void mockUserHasRightAtSupervisoryNodes(List<String> rightNames,
      Set<Pair<UUID, UUID>> programNodePairs) {
    doNothing().when(permissionService)
        .hasPermissionForSupervisoryNodes(rightNames, programNodePairs);
  }

  protected void mockUserHasRightForProgram(List<String> rightNames, UUID programId) {
    doNothing().when(permissionService).hasPermissionForProgram(rightNames, programId);
  }

  protected void mockUserCanViewBottomUpQuantification(BottomUpQuantification buq) {
    doNothing().when(permissionService).canViewBottomUpQuantification(buq);
  }

  protected void mockUserViewsBottomUpQuantificationsOf(
      Set<Pair<UUID, UUID>> programFacilityPairs) {
    doReturn(Optional.of(programFacilityPairs))
        .when(permissionService).getViewableProgramFacilityPairs();
  }

  protected void mockUserViewsAllBottomUpQuantifications() {
    doReturn(Optional.empty()).when(permissionService).getViewableProgramFacilityPairs();
  }

  protected void mockUserHasNoRight(String rightName) {
    doThrow(new PermissionMessageException(
        new Message(MessageKeys.ERROR_NO_FOLLOWING_PERMISSION, rightName)))
        .when(permissionService).hasPermission(rightName);
  }

  protected void mockUserHasNoRight(String rightName, UUID programId, UUID facilityId) {
    doThrow(new PermissionMessageException(
        new Message(MessageKeys.ERROR_NO_FOLLOWING_PERMISSION, rightName)))
        .when(permissionService).hasPermission(rightName, programId, facilityId);
  }

  /**
   * Denies every permission check, so that a test grants only the exact checks it expects.
   */
  protected void mockUserHasNoRights() {
    PermissionMessageException exception = new PermissionMessageException(
        new Message(MessageKeys.ERROR_NO_FOLLOWING_PERMISSION, "any"));
    doThrow(exception).when(permissionService).hasPermission(any());
    doThrow(exception).when(permissionService).hasPermission(any(), any(), any());
    doThrow(exception).when(permissionService).hasAtLeastOnePermission(any());
    doThrow(exception).when(permissionService).hasAtLeastOnePermission(any(), any(), any());
    doThrow(exception).when(permissionService).canViewBottomUpQuantification(any());
    doThrow(exception).when(permissionService)
        .hasPermissionForSupervisoryNode(any(), any(), any());
    doThrow(exception).when(permissionService).hasPermissionForProgram(any(), any());
    doThrow(exception).when(permissionService).hasPermissionForSupervisoryNodes(any(), any());
    doThrow(exception).when(permissionService).getViewableProgramFacilityPairs();
    doThrow(exception).when(permissionService).canView(any(), any(), any(), any());
    doThrow(exception).when(permissionService).getViewableProgramFacilityPairs(any(), any());
  }

  public static class SaveAnswer<T extends BaseEntity> implements Answer<T> {

    @Override
    public T answer(InvocationOnMock invocation) {
      T obj = (T) invocation.getArguments()[0];

      if (null == obj) {
        return null;
      }

      if (null == obj.getId()) {
        obj.setId(UUID.randomUUID());
      }

      return obj;
    }

  }

}
