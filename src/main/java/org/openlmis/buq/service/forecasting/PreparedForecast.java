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

package org.openlmis.buq.service.forecasting;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;

/**
 * A prepared forecast and the program's products that have no forecasting setting.
 */
@Getter
@AllArgsConstructor
public class PreparedForecast {

  private final Forecast forecast;
  private final List<BasicOrderableDto> productsWithoutSetting;

}
