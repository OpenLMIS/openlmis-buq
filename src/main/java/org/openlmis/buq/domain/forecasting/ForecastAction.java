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

package org.openlmis.buq.domain.forecasting;

import static org.openlmis.buq.domain.forecasting.ForecastStatus.AUTHORIZED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.DRAFT;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.IN_APPROVAL;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.REJECTED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.SUBMITTED;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * An action on an existing forecast, with the statuses it may start from.
 */
public enum ForecastAction {
  SUBMIT(DRAFT, REJECTED),
  AUTHORIZE(SUBMITTED),
  APPROVE(AUTHORIZED, IN_APPROVAL),
  REJECT(AUTHORIZED, IN_APPROVAL),
  DELETE(DRAFT);

  private final Set<ForecastStatus> allowedStatuses;

  ForecastAction(ForecastStatus... allowedStatuses) {
    this.allowedStatuses = EnumSet.copyOf(Arrays.asList(allowedStatuses));
  }

  public boolean isAllowedFrom(ForecastStatus status) {
    return allowedStatuses.contains(status);
  }
}
