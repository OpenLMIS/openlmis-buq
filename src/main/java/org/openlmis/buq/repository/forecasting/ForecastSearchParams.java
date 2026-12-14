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

package org.openlmis.buq.repository.forecasting;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import org.openlmis.buq.domain.forecasting.ForecastStatus;

/**
 * Filters of a forecast search. A null filter, or no statuses, matches any value.
 */
@Getter
public final class ForecastSearchParams {

  private final UUID facilityId;
  private final UUID programId;
  private final Integer targetYear;
  private final Set<ForecastStatus> statuses;

  /**
   * Creates the filters; null statuses mean any status.
   */
  public ForecastSearchParams(UUID facilityId, UUID programId, Integer targetYear,
      Set<ForecastStatus> statuses) {
    this.facilityId = facilityId;
    this.programId = programId;
    this.targetYear = targetYear;
    this.statuses = null == statuses ? Collections.emptySet() : statuses;
  }

}
