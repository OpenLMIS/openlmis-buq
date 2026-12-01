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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.Test;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastSearchParams;
import org.springframework.util.LinkedMultiValueMap;

public class QueryForecastSearchParamsTest {

  private static final String STATUS = "status";

  private final LinkedMultiValueMap<String, String> query = new LinkedMultiValueMap<>();

  @Test
  public void shouldMatchAnythingWithoutParameters() {
    ForecastSearchParams params = QueryForecastSearchParams.parse(query);

    assertThat(params.getFacilityId()).isNull();
    assertThat(params.getProgramId()).isNull();
    assertThat(params.getTargetYear()).isNull();
    assertThat(params.getStatuses()).isEmpty();
  }

  @Test
  public void shouldParseEveryParameter() {
    UUID facilityId = UUID.randomUUID();
    UUID programId = UUID.randomUUID();
    query.add("facilityId", facilityId.toString());
    query.add("programId", programId.toString());
    query.add("targetYear", "2027");
    query.add(STATUS, "DRAFT");
    query.add(STATUS, "APPROVED");

    ForecastSearchParams params = QueryForecastSearchParams.parse(query);

    assertThat(params.getFacilityId()).isEqualTo(facilityId);
    assertThat(params.getProgramId()).isEqualTo(programId);
    assertThat(params.getTargetYear()).isEqualTo(2027);
    assertThat(params.getStatuses())
        .containsExactlyInAnyOrder(ForecastStatus.DRAFT, ForecastStatus.APPROVED);
  }

  @Test
  public void shouldIgnorePagingParameters() {
    query.add("page", "1");
    query.add("size", "10");
    query.add("sort", "createdDate,desc");

    assertThat(QueryForecastSearchParams.parse(query).getStatuses()).isEmpty();
  }

  @Test
  public void shouldRefuseUnknownParameter() {
    query.add("facility", UUID.randomUUID().toString());

    assertInvalid("facility");
  }

  @Test
  public void shouldRefuseUnknownStatus() {
    query.add(STATUS, "FINAL");

    assertInvalid(STATUS);
  }

  @Test
  public void shouldRefuseTargetYearThatIsNotAWholeNumber() {
    query.add("targetYear", "2027.5");

    assertInvalid("targetYear");
  }

  @Test
  public void shouldRefuseMalformedUuid() {
    query.add("programId", "not-a-uuid");

    assertThatThrownBy(() -> QueryForecastSearchParams.parse(query))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_INVALID_FORMAT_UUID)
        .hasMessageContaining("programId");
  }

  private void assertInvalid(String parameter) {
    assertThatThrownBy(() -> QueryForecastSearchParams.parse(query))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageStartingWith(MessageKeys.ERROR_FORECAST_SEARCH_PARAMETER_INVALID + ": "
            + parameter + ", ");
  }

}
