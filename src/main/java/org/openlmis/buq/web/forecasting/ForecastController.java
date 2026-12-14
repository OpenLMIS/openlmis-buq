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

import javax.validation.Valid;
import org.openlmis.buq.dto.forecasting.ForecastDto;
import org.openlmis.buq.dto.forecasting.ForecastPrepareRequest;
import org.openlmis.buq.service.forecasting.ForecastService;
import org.openlmis.buq.service.forecasting.PreparedForecast;
import org.openlmis.buq.service.role.ForecastingRights;
import org.openlmis.buq.service.role.PermissionService;
import org.openlmis.buq.web.BaseController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Controller used to expose forecasts via HTTP.
 */
@Controller
@RequestMapping(ForecastController.RESOURCE_PATH)
@Transactional
public class ForecastController extends BaseController {

  public static final String RESOURCE_PATH = API_PATH + "/forecasts";

  @Autowired
  private PermissionService permissionService;

  @Autowired
  private ForecastService forecastService;

  /**
   * Prepares a DRAFT forecast for the facility, program and year, or recalculates an existing
   * DRAFT. The body is validated before the right check, which needs both ids: without them the
   * right would be checked regardless of program and facility.
   */
  @PostMapping("/prepare")
  @ResponseStatus(HttpStatus.CREATED)
  @ResponseBody
  public ForecastDto prepare(@RequestBody @Valid ForecastPrepareRequest request) {
    permissionService.hasPermission(ForecastingRights.PREPARE, request.getProgramId(),
        request.getFacilityId());

    PreparedForecast prepared = forecastService.prepare(request.getFacilityId(),
        request.getProgramId(), request.getTargetYear(), request.getCatchmentPopulation());

    return ForecastDto.newInstance(prepared.getForecast(), prepared.getProductsWithoutSetting());
  }

}
