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

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.validation.Valid;
import org.apache.commons.lang3.tuple.Pair;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastAction;
import org.openlmis.buq.dto.forecasting.ForecastDto;
import org.openlmis.buq.dto.forecasting.ForecastPrepareRequest;
import org.openlmis.buq.dto.forecasting.ForecastRejectionRequest;
import org.openlmis.buq.repository.forecasting.ForecastRepository;
import org.openlmis.buq.repository.forecasting.ForecastSearchParams;
import org.openlmis.buq.service.forecasting.ForecastService;
import org.openlmis.buq.service.forecasting.PreparedForecast;
import org.openlmis.buq.service.role.ForecastingRights;
import org.openlmis.buq.service.role.PermissionService;
import org.openlmis.buq.util.Pagination;
import org.openlmis.buq.web.BaseController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Controller used to expose forecasts via HTTP.
 */
@Controller
@SuppressWarnings("PMD.TooManyMethods")
@RequestMapping(ForecastController.RESOURCE_PATH)
@Transactional
public class ForecastController extends BaseController {

  public static final String RESOURCE_PATH = API_PATH + "/forecasts";

  private static final String PROGRAM_ID = "programId";

  @Autowired
  private PermissionService permissionService;

  @Autowired
  private ForecastService forecastService;

  @Autowired
  private ForecastRepository forecastRepository;

  /**
   * Searches the forecasts the user may view, by facility, program, target year and status.
   * Results carry no line items or status history.
   */
  @GetMapping
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public Page<ForecastDto> search(
      @RequestParam(required = false) MultiValueMap<String, String> queryParams,
      Pageable pageable) {
    permissionService.hasAtLeastOnePermission(ForecastingRights.ALL);
    ForecastSearchParams params = QueryForecastSearchParams.parse(queryParams);

    Optional<Set<Pair<UUID, UUID>>> programFacilityPairs = permissionService
        .getViewableProgramFacilityPairs(ForecastingRights.SUPERVISION, ForecastingRights.MANAGE);
    Page<Forecast> page = programFacilityPairs.isPresent()
        ? forecastRepository.search(params, programFacilityPairs.get(), pageable)
        : forecastRepository.search(params, pageable);

    return toSummaryPage(page, pageable);
  }

  /**
   * Lists the program's forecasts that wait for approval at the user's supervisory nodes.
   */
  @GetMapping("/forApproval")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public Page<ForecastDto> getForApproval(@RequestParam(PROGRAM_ID) UUID programId,
      Pageable pageable) {
    List<String> approveRight = Collections.singletonList(ForecastingRights.APPROVE);
    permissionService.hasPermissionForProgram(approveRight, programId);

    Set<Pair<UUID, UUID>> programNodePairs = permissionService.getProgramNodePairs(approveRight)
        .stream()
        .filter(pair -> programId.equals(pair.getLeft()))
        .collect(Collectors.toSet());

    return toSummaryPage(forecastRepository.searchApprovable(programNodePairs, pageable),
        pageable);
  }

  /**
   * Gets the forecast with its line items and status history.
   */
  @GetMapping("/{id}")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ForecastDto getForecast(@PathVariable("id") UUID id) {
    Forecast forecast = forecastService.findForecast(id);
    permissionService.canView(ForecastingRights.SUPERVISION, ForecastingRights.MANAGE,
        forecast.getProgramId(), forecast.getFacilityId());
    return toDto(forecast);
  }

  /**
   * Deletes a DRAFT forecast.
   */
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable("id") UUID id) {
    Forecast forecast = forecastService.findForecastForUpdate(id);
    checkFacilityRight(ForecastingRights.PREPARE, forecast);
    forecast.checkCan(ForecastAction.DELETE);
    forecastService.delete(forecast);
  }

  /**
   * Retrieves the audit log of the forecast, from its JaVers snapshots.
   *
   * @param author              the author of the changes to return; empty for any author.
   * @param changedPropertyName the property whose changes to return; empty for any property.
   * @param page                the page and size of the changes to return.
   */
  @GetMapping("/{id}/auditLog")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ResponseEntity<String> getForecastAuditLog(@PathVariable("id") UUID id,
      @RequestParam(name = "author", required = false, defaultValue = "") String author,
      @RequestParam(name = "changedPropertyName", required = false, defaultValue = "")
      String changedPropertyName, Pageable page) {
    forecastService.findForecast(id);
    permissionService.hasPermission(ForecastingRights.MANAGE);
    return getAuditLogResponse(Forecast.class, id, author, changedPropertyName, page);
  }

  /**
   * Prepares a DRAFT forecast for the facility, program and year, or recalculates an existing
   * DRAFT or REJECTED one as a DRAFT. The body is validated before the right check, which needs
   * both ids: without them the right would be checked regardless of program and facility.
   */
  @PostMapping("/prepare")
  @ResponseStatus(HttpStatus.CREATED)
  @ResponseBody
  public ForecastDto prepare(@RequestBody @Valid ForecastPrepareRequest request) {
    permissionService.hasPermission(ForecastingRights.PREPARE, request.getProgramId(),
        request.getFacilityId());

    PreparedForecast prepared = forecastService.prepare(request.getFacilityId(),
        request.getProgramId(), request.getTargetYear(), request.getCatchmentPopulation());

    return ForecastDto.newInstance(prepared.getForecast(),
        forecastService.findRejections(prepared.getForecast()),
        prepared.getProductsWithoutSetting());
  }

  /**
   * Submits a DRAFT or REJECTED forecast; on a program that skips authorization, it is
   * authorized too.
   */
  @PostMapping("/{id}/submit")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ForecastDto submit(@PathVariable("id") UUID id) {
    Forecast forecast = forecastService.findForecastForUpdate(id);
    checkFacilityRight(ForecastingRights.SUBMIT, forecast);
    forecast.checkCan(ForecastAction.SUBMIT);
    return toDto(forecastService.submit(forecast));
  }

  /**
   * Authorizes a SUBMITTED forecast and sends it to the supervisory node that approves it.
   */
  @PostMapping("/{id}/authorize")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ForecastDto authorize(@PathVariable("id") UUID id) {
    Forecast forecast = forecastService.findForecastForUpdate(id);
    checkFacilityRight(ForecastingRights.AUTHORIZE, forecast);
    forecast.checkCan(ForecastAction.AUTHORIZE);
    return toDto(forecastService.authorize(forecast));
  }

  /**
   * Approves the forecast at its current supervisory node.
   */
  @PostMapping("/{id}/approve")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ForecastDto approve(@PathVariable("id") UUID id) {
    Forecast forecast = forecastService.findForecastForUpdate(id);
    checkFacilityRight(ForecastingRights.APPROVE, forecast);
    forecast.checkCan(ForecastAction.APPROVE);
    checkApproverAtNode(forecast);
    return toDto(forecastService.approve(forecast));
  }

  /**
   * Rejects the forecast at its current supervisory node, with at least one rejection reason.
   */
  @PostMapping("/{id}/reject")
  @ResponseStatus(HttpStatus.OK)
  @ResponseBody
  public ForecastDto reject(@PathVariable("id") UUID id,
      @RequestBody ForecastRejectionRequest request) {
    Forecast forecast = forecastService.findForecastForUpdate(id);
    checkFacilityRight(ForecastingRights.APPROVE, forecast);
    forecast.checkCan(ForecastAction.REJECT);
    checkApproverAtNode(forecast);
    return toDto(forecastService.reject(forecast, request));
  }

  // The right is checked before the status, so that a user without it learns nothing about the
  // forecast from the answer.
  private void checkFacilityRight(String rightName, Forecast forecast) {
    permissionService.hasPermission(rightName, forecast.getProgramId(), forecast.getFacilityId());
  }

  // Rights at a node reach the facilities of its child nodes too, but approval moves one node at
  // a time, so the approver needs the right at the node the forecast waits at.
  private void checkApproverAtNode(Forecast forecast) {
    permissionService.hasPermissionForSupervisoryNode(
        Collections.singletonList(ForecastingRights.APPROVE), forecast.getProgramId(),
        forecast.getSupervisoryNodeId());
  }

  private ForecastDto toDto(Forecast forecast) {
    return ForecastDto.newInstance(forecast, forecastService.findRejections(forecast));
  }

  private Page<ForecastDto> toSummaryPage(Page<Forecast> page, Pageable pageable) {
    List<ForecastDto> content = page.getContent().stream()
        .map(ForecastDto::newSummary)
        .collect(Collectors.toList());
    return Pagination.getPage(content, pageable, page.getTotalElements());
  }

}
