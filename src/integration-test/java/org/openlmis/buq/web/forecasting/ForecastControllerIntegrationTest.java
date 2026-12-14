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

package org.openlmis.buq.web.forecasting;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.junit.Assert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.jayway.restassured.response.ValidatableResponse;
import guru.nidi.ramltester.junit.RamlMatchers;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.apache.http.HttpStatus;
import org.junit.Test;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.builder.OrderableDtoDataBuilder;
import org.openlmis.buq.builder.PopulationSegmentDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.service.forecasting.PreparedForecast;
import org.openlmis.buq.service.role.ForecastingRights;
import org.openlmis.buq.util.Message;
import org.openlmis.buq.web.BaseWebIntegrationTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

@SuppressWarnings("PMD.TooManyMethods")
public class ForecastControllerIntegrationTest extends BaseWebIntegrationTest {

  private static final String PREPARE_URL = ForecastController.RESOURCE_PATH + "/prepare";

  private static final String FACILITY_ID = "facilityId";
  private static final String PROGRAM_ID = "programId";
  private static final String TARGET_YEAR = "targetYear";
  private static final String CATCHMENT_POPULATION = "catchmentPopulation";
  private static final String MESSAGE = "message";

  private static final int YEAR = 2027;
  private static final int CATCHMENT = 100000;

  private final UUID facilityId = UUID.randomUUID();
  private final UUID programId = UUID.randomUUID();
  private final BasicOrderableDto unconfigured = new OrderableDtoDataBuilder()
      .withProductCode("U-1")
      .withFullProductName("Unconfigured product")
      .buildAsDto();
  private final Forecast forecast = new ForecastDataBuilder()
      .withFacilityId(facilityId)
      .withProgramId(programId)
      .withTargetYear(YEAR)
      .withCatchmentPopulation(CATCHMENT)
      .withLineItem(new ForecastLineItemDataBuilder()
          .withPopulationSegment(new PopulationSegmentDataBuilder().build())
          .build())
      .withLineItem(new ForecastLineItemDataBuilder().asSupply().build())
      .build();

  @Test
  public void shouldPrepareForecast() {
    givenPrepareReturnsForecast(CATCHMENT);

    post(requestBody())
        .statusCode(HttpStatus.SC_CREATED)
        .body("id", is(forecast.getId().toString()))
        .body(FACILITY_ID, is(facilityId.toString()))
        .body(PROGRAM_ID, is(programId.toString()))
        .body(TARGET_YEAR, is(YEAR))
        .body("status", is("DRAFT"))
        .body(CATCHMENT_POPULATION, is(CATCHMENT))
        .body("lineItems", hasSize(2))
        .body("lineItems[0].type", is("VACCINE"))
        .body("lineItems[0].orderableId",
            is(forecast.getLineItems().get(0).getOrderableId().toString()))
        .body("lineItems[1].type", is("SUPPLY"))
        .body("productsWithoutSetting", hasSize(1))
        .body("productsWithoutSetting[0].id", is(unconfigured.getId().toString()))
        .body("productsWithoutSetting[0].productCode", is("U-1"))
        .body("productsWithoutSetting[0].fullProductName", is("Unconfigured product"));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnAmountsAsJsonNumbers() {
    givenPrepareReturnsForecast(CATCHMENT);

    post(requestBody())
        .statusCode(HttpStatus.SC_CREATED)
        .body(TARGET_YEAR, isA(Integer.class))
        .body(CATCHMENT_POPULATION, isA(Integer.class))
        .body("lineItems[0].dosesPerTarget", isA(Integer.class))
        .body("lineItems[0].targetPopulation", isA(Integer.class))
        .body("lineItems[0].annualDemand", isA(Integer.class))
        .body("lineItems[0].bufferStock", isA(Integer.class))
        .body("lineItems[0].forecastedAmount", isA(Integer.class))
        .body("lineItems[0].coveragePercentage", isA(Number.class))
        .body("lineItems[0].wastagePercentage", isA(Number.class))
        .body("lineItems[0].bufferMonths", isA(Number.class))
        .body("lineItems[1].forecastedAmount", isA(Integer.class));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldPassMissingCatchmentToServiceAsNull() {
    mockUserHasRight(ForecastingRights.PREPARE, programId, facilityId);
    given(forecastService.prepare(eq(facilityId), eq(programId), eq(YEAR), isNull()))
        .willReturn(new PreparedForecast(forecast, Collections.emptyList()));
    Map<String, Object> body = requestBody();
    body.remove(CATCHMENT_POPULATION);

    post(body)
        .statusCode(HttpStatus.SC_CREATED)
        .body("productsWithoutSetting", hasSize(0));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldCheckPrepareRightForProgramAndFacility() {
    givenPrepareReturnsForecast(CATCHMENT);

    post(requestBody()).statusCode(HttpStatus.SC_CREATED);

    verify(permissionService).hasPermission(ForecastingRights.PREPARE, programId, facilityId);
  }

  @Test
  public void shouldReturnForbiddenWithoutRight() {
    mockUserHasNoRight(ForecastingRights.PREPARE, programId, facilityId);

    post(requestBody())
        .statusCode(HttpStatus.SC_FORBIDDEN)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_NO_FOLLOWING_PERMISSION));

    verify(forecastService, never()).prepare(any(), any(), any(), any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnUnauthorizedWithoutToken() {
    restAssured.given()
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .body(requestBody())
        .when()
        .post(PREPARE_URL)
        .then()
        .statusCode(HttpStatus.SC_UNAUTHORIZED);

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldReturnBadRequestWhenFacilityIdMissing() {
    assertBadRequestWithoutRightCheck(FACILITY_ID);
  }

  @Test
  public void shouldReturnBadRequestWhenProgramIdMissing() {
    assertBadRequestWithoutRightCheck(PROGRAM_ID);
  }

  @Test
  public void shouldReturnBadRequestWhenTargetYearMissing() {
    assertBadRequestWithoutRightCheck(TARGET_YEAR);
  }

  @Test
  public void shouldReturnBadRequestForNegativeCatchment() {
    Map<String, Object> body = requestBody();
    body.put(CATCHMENT_POPULATION, -1);

    post(body)
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_VALIDATION_FIELD_INVALID))
        .body(MESSAGE, containsString(CATCHMENT_POPULATION));

    verify(forecastService, never()).prepare(any(), any(), any(), any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  @Test
  public void shouldPassServiceValidationErrorThrough() {
    mockUserHasRight(ForecastingRights.PREPARE, programId, facilityId);
    given(forecastService.prepare(facilityId, programId, YEAR, CATCHMENT))
        .willThrow(new ValidationMessageException(
            new Message(MessageKeys.ERROR_FORECAST_NOT_DRAFT, "SUBMITTED")));

    post(requestBody())
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_FORECAST_NOT_DRAFT))
        .body(MESSAGE, containsString("SUBMITTED"));

    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void assertBadRequestWithoutRightCheck(String missingField) {
    Map<String, Object> body = requestBody();
    body.remove(missingField);

    post(body)
        .statusCode(HttpStatus.SC_BAD_REQUEST)
        .body(MESSAGE_KEY, is(MessageKeys.ERROR_VALIDATION_FIELD_INVALID))
        .body(MESSAGE, containsString(missingField));

    verify(permissionService, never()).hasPermission(anyString(), any(), any());
    verify(forecastService, never()).prepare(any(), any(), any(), any());
    assertThat(RAML_ASSERT_MESSAGE, restAssured.getLastReport(), RamlMatchers.hasNoViolations());
  }

  private void givenPrepareReturnsForecast(int catchment) {
    mockUserHasRight(ForecastingRights.PREPARE, programId, facilityId);
    given(forecastService.prepare(eq(facilityId), eq(programId), eq(YEAR), eq(catchment)))
        .willReturn(new PreparedForecast(forecast, Collections.singletonList(unconfigured)));
  }

  private Map<String, Object> requestBody() {
    Map<String, Object> body = new HashMap<>();
    body.put(FACILITY_ID, facilityId.toString());
    body.put(PROGRAM_ID, programId.toString());
    body.put(TARGET_YEAR, YEAR);
    body.put(CATCHMENT_POPULATION, CATCHMENT);
    return body;
  }

  private ValidatableResponse post(Map<String, Object> body) {
    return restAssured.given()
        .header(HttpHeaders.AUTHORIZATION, getTokenHeader())
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .body(body)
        .when()
        .post(PREPARE_URL)
        .then();
  }

}
