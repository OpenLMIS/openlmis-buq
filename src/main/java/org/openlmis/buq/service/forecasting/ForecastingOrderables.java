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

import java.util.Optional;
import java.util.UUID;
import org.apache.commons.lang3.StringUtils;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.service.referencedata.OrderableReferenceDataService;
import org.openlmis.buq.util.Message;

/**
 * Orderable lookups shared by the forecasting configuration services. Each caller passes its own
 * message keys.
 */
final class ForecastingOrderables {

  private ForecastingOrderables() {
  }

  static BasicOrderableDto find(OrderableReferenceDataService orderableReferenceDataService,
      UUID orderableId, String notFoundKey) {
    return Optional.ofNullable(orderableReferenceDataService.findOne(orderableId))
        .orElseThrow(() -> new ValidationMessageException(new Message(notFoundKey, orderableId)));
  }

  static String requireCommodityType(BasicOrderableDto orderable, String missingKey) {
    String commodityType = orderable.getCommodityType();
    if (StringUtils.isBlank(commodityType)) {
      throw new ValidationMessageException(new Message(missingKey, orderable.getProductCode()));
    }
    return commodityType;
  }

}
