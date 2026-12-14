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

package org.openlmis.buq.dto.forecasting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.validation.Validation;
import javax.validation.Validator;
import org.junit.Test;

public class ForecastPrepareRequestTest {

  private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory()
      .getValidator();

  private final ForecastPrepareRequest request = new ForecastPrepareRequest(UUID.randomUUID(),
      UUID.randomUUID(), 2027, 1000);

  @Test
  public void shouldAcceptValidRequest() {
    assertThat(invalidFields()).isEmpty();
  }

  @Test
  public void shouldAcceptMissingCatchmentPopulation() {
    request.setCatchmentPopulation(null);
    assertThat(invalidFields()).isEmpty();
  }

  @Test
  public void shouldAcceptZeroCatchmentPopulation() {
    request.setCatchmentPopulation(0);
    assertThat(invalidFields()).isEmpty();
  }

  @Test
  public void shouldRefuseNegativeCatchmentPopulation() {
    request.setCatchmentPopulation(-1);
    assertThat(invalidFields()).containsExactly("catchmentPopulation");
  }

  @Test
  public void shouldRefuseMissingIdsAndYear() {
    request.setFacilityId(null);
    request.setProgramId(null);
    request.setTargetYear(null);
    assertThat(invalidFields())
        .containsExactlyInAnyOrder("facilityId", "programId", "targetYear");
  }

  @Test
  public void shouldRefuseTargetYearOutsideRange() {
    request.setTargetYear(1899);
    assertThat(invalidFields()).containsExactly("targetYear");
    request.setTargetYear(3000);
    assertThat(invalidFields()).containsExactly("targetYear");
    request.setTargetYear(2999);
    assertThat(invalidFields()).isEmpty();
  }

  private Set<String> invalidFields() {
    return VALIDATOR.validate(request).stream()
        .map(violation -> violation.getPropertyPath().toString())
        .collect(Collectors.toSet());
  }

}
