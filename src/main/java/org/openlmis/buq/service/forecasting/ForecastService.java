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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastAction;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.domain.forecasting.ForecastingSetting;
import org.openlmis.buq.domain.forecasting.SupplyRatio;
import org.openlmis.buq.dto.forecasting.ForecastRejectionRequest;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.dto.referencedata.FacilityDto;
import org.openlmis.buq.dto.referencedata.ProgramDto;
import org.openlmis.buq.dto.referencedata.SupervisoryNodeDto;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastRejectionRepository;
import org.openlmis.buq.repository.forecasting.ForecastRepository;
import org.openlmis.buq.repository.forecasting.ForecastStatusChangeRepository;
import org.openlmis.buq.repository.forecasting.ForecastingSettingRepository;
import org.openlmis.buq.repository.forecasting.SupplyRatioRepository;
import org.openlmis.buq.service.RequestParameters;
import org.openlmis.buq.service.referencedata.FacilityReferenceDataService;
import org.openlmis.buq.service.referencedata.OrderableReferenceDataService;
import org.openlmis.buq.service.referencedata.ProgramReferenceDataService;
import org.openlmis.buq.service.referencedata.SupervisoryNodeReferenceDataService;
import org.openlmis.buq.service.referencedata.SupplyLineReferenceDataService;
import org.openlmis.buq.util.AuthenticationHelper;
import org.openlmis.buq.util.FacilitySupportsProgramHelper;
import org.openlmis.buq.util.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@SuppressWarnings("PMD.TooManyMethods")
public class ForecastService {

  static final String CATCHMENT_POPULATION = "catchmentPopulation";
  private static final String PROGRAM_CODE_PARAMETER = "program";

  @Autowired
  private ForecastRepository forecastRepository;

  @Autowired
  private ForecastingSettingRepository forecastingSettingRepository;

  @Autowired
  private SupplyRatioRepository supplyRatioRepository;

  @Autowired
  private FacilityReferenceDataService facilityReferenceDataService;

  @Autowired
  private ProgramReferenceDataService programReferenceDataService;

  @Autowired
  private OrderableReferenceDataService orderableReferenceDataService;

  @Autowired
  private FacilitySupportsProgramHelper facilitySupportsProgramHelper;

  @Autowired
  private AuthenticationHelper authenticationHelper;

  @Autowired
  private ForecastCalculator forecastCalculator;

  @Autowired
  private ForecastStatusChangeRepository forecastStatusChangeRepository;

  @Autowired
  private ForecastRejectionRepository forecastRejectionRepository;

  @Autowired
  private SupervisoryNodeReferenceDataService supervisoryNodeReferenceDataService;

  @Autowired
  private SupplyLineReferenceDataService supplyLineReferenceDataService;

  /**
   * Creates a DRAFT forecast for the facility, program and year, or recalculates the line items
   * of an existing DRAFT. A REJECTED forecast goes back to DRAFT and is recalculated. The
   * catchment population comes from the argument or, when it is null, from the facility's extra
   * data.
   */
  @Transactional
  public PreparedForecast prepare(UUID facilityId, UUID programId, Integer targetYear,
      Integer catchmentPopulation) {
    FacilityDto facility = findResource(facilityId, facilityReferenceDataService::findOne,
        MessageKeys.ERROR_FACILITY_NOT_FOUND);
    ProgramDto program = findResource(programId, programReferenceDataService::findOne,
        MessageKeys.ERROR_PROGRAM_NOT_FOUND);
    facilitySupportsProgramHelper.checkIfFacilitySupportsProgram(facility, programId);
    int catchment = resolveCatchmentPopulation(catchmentPopulation, facility);

    Optional<Forecast> existing = forecastRepository
        .findByFacilityIdAndProgramIdAndTargetYear(facilityId, programId, targetYear);
    existing.filter(forecast -> ForecastStatus.DRAFT != forecast.getStatus()
            && ForecastStatus.REJECTED != forecast.getStatus())
        .ifPresent(forecast -> {
          throw new ValidationMessageException(
              new Message(MessageKeys.ERROR_FORECAST_NOT_DRAFT, forecast.getStatus()));
        });

    Map<UUID, BasicOrderableDto> orderablesById = orderableReferenceDataService
        .findAll(RequestParameters.init().set(PROGRAM_CODE_PARAMETER, program.getCode()))
        .stream()
        .collect(Collectors.toMap(BasicOrderableDto::getId, Function.identity(),
            (first, second) -> first));
    List<ForecastingSetting> settings = forecastingSettingRepository.findByProgramId(programId)
        .stream()
        .filter(setting -> orderablesById.containsKey(setting.getOrderableId()))
        .sorted(Comparator.comparing(ForecastingSetting::getOrderableId))
        .collect(Collectors.toList());
    List<SupplyRatio> ratios = findRatios(settings);

    List<ForecastLineItem> lineItems = settings.stream()
        .map(setting -> forecastCalculator.vaccineLineItem(setting, catchment))
        .collect(Collectors.toList());
    lineItems.addAll(forecastCalculator.supplyLineItems(lineItems,
        ratios.stream().collect(Collectors.groupingBy(SupplyRatio::getVaccineOrderableId)),
        orderablesById));

    Forecast forecast = existing
        .map(draft -> emptyDraft(draft, catchment))
        .orElseGet(() -> newForecast(facilityId, programId, targetYear, catchment));
    forecast.replaceLineItems(lineItems);

    // save, then flush: the audit log records save(..) but not saveAndFlush(..)
    Forecast saved = forecastRepository.save(forecast);
    forecastRepository.flush();

    return new PreparedForecast(saved, productsWithoutSetting(orderablesById, settings, ratios));
  }

  /**
   * Finds the forecast without locking it, for reading.
   */
  public Forecast findForecast(UUID id) {
    return forecastRepository.findById(id).orElseThrow(() -> forecastNotFound(id));
  }

  /**
   * Finds the forecast and locks it until the transaction ends, for a status change or delete.
   * It must be the transaction's first read of the forecast, or the lock guards a stale copy.
   */
  public Forecast findForecastForUpdate(UUID id) {
    return forecastRepository.findLockedById(id).orElseThrow(() -> forecastNotFound(id));
  }

  /**
   * Submits a DRAFT or REJECTED forecast. On a program that skips authorization, the forecast
   * is authorized in the same step, at the supervisory node that approves it.
   */
  @Transactional
  public Forecast submit(Forecast forecast) {
    forecast.checkCan(ForecastAction.SUBMIT);
    ProgramDto program = findResource(forecast.getProgramId(),
        programReferenceDataService::findOne, MessageKeys.ERROR_PROGRAM_NOT_FOUND);
    UUID supervisoryNodeId = Boolean.TRUE.equals(program.getSkipAuthorization())
        ? findApprovingNode(forecast)
        : null;

    UUID authorId = currentUserId();
    forecast.submit(authorId);
    if (null != supervisoryNodeId) {
      forecast.authorize(authorId, supervisoryNodeId);
    }

    return forecastRepository.save(forecast);
  }

  /**
   * Authorizes a SUBMITTED forecast at the supervisory node of its facility and program.
   */
  @Transactional
  public Forecast authorize(Forecast forecast) {
    forecast.checkCan(ForecastAction.AUTHORIZE);
    forecast.authorize(currentUserId(), findApprovingNode(forecast));
    return forecastRepository.save(forecast);
  }

  /**
   * Approves the forecast at its current supervisory node, which moves it on to the parent node
   * unless the node has a supply line for the program or no parent.
   */
  @Transactional
  public Forecast approve(Forecast forecast) {
    forecast.checkCan(ForecastAction.APPROVE);
    UUID nodeId = forecast.getSupervisoryNodeId();
    SupervisoryNodeDto node = supervisoryNodeReferenceDataService.findOne(nodeId);
    // without the node there is no telling whether approval goes on, so it doesn't end here
    if (null == node) {
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_SUPERVISORY_NODE_MISSING, nodeId));
    }
    UUID parentNodeId = node.getParentNodeId();
    boolean nodeHasSupplyLine = !supplyLineReferenceDataService
        .search(forecast.getProgramId(), nodeId)
        .isEmpty();

    forecast.approve(currentUserId(), parentNodeId, nodeHasSupplyLine);
    return forecastRepository.save(forecast);
  }

  /**
   * Rejects the forecast with at least one rejection reason, recorded on the status change.
   */
  @Transactional
  public Forecast reject(Forecast forecast, ForecastRejectionRequest request) {
    if (null == request || null == request.getRejectionReasonIds()
        || request.getRejectionReasonIds().isEmpty()
        || request.getRejectionReasonIds().contains(null)) {
      throw new ValidationMessageException(MessageKeys.ERROR_FORECAST_REJECTION_REASON_REQUIRED);
    }

    ForecastStatusChange statusChange = forecast.reject(currentUserId());
    // persisted on its own so that the rejection refers to this instance, not a merged copy
    forecastStatusChangeRepository.save(statusChange);
    final Forecast saved = forecastRepository.save(forecast);

    ForecastRejection rejection = new ForecastRejection();
    rejection.setStatusChange(statusChange);
    rejection.setRejectionReasonIds(
        new ArrayList<>(new LinkedHashSet<>(request.getRejectionReasonIds())));
    rejection.setGeneralComments(request.getGeneralComments());
    forecastRejectionRepository.save(rejection);

    return saved;
  }

  /**
   * Deletes a DRAFT forecast with its line items, status changes and rejections.
   */
  @Transactional
  public void delete(Forecast forecast) {
    forecast.checkCan(ForecastAction.DELETE);
    forecastRepository.delete(forecast);
  }

  /**
   * Returns the forecast's rejections by the id of the status change they belong to.
   */
  public Map<UUID, ForecastRejection> findRejections(Forecast forecast) {
    Set<UUID> rejectedStatusChangeIds = forecast.getStatusChanges().stream()
        .filter(statusChange -> ForecastStatus.REJECTED == statusChange.getStatus())
        .map(ForecastStatusChange::getId)
        .filter(Objects::nonNull)
        .collect(Collectors.toSet());
    if (rejectedStatusChangeIds.isEmpty()) {
      return Collections.emptyMap();
    }

    return forecastRejectionRepository.findByStatusChangeIdIn(rejectedStatusChangeIds).stream()
        .collect(Collectors.toMap(rejection -> rejection.getStatusChange().getId(),
            Function.identity()));
  }

  private UUID findApprovingNode(Forecast forecast) {
    SupervisoryNodeDto node = supervisoryNodeReferenceDataService
        .findSupervisoryNode(forecast.getProgramId(), forecast.getFacilityId());
    if (null == node) {
      throw new ValidationMessageException(new Message(
          MessageKeys.ERROR_FORECAST_SUPERVISORY_NODE_NOT_FOUND, forecast.getProgramId(),
          forecast.getFacilityId()));
    }
    return node.getId();
  }

  private UUID currentUserId() {
    return authenticationHelper.getCurrentUser().getId();
  }

  private ContentNotFoundMessageException forecastNotFound(UUID id) {
    return new ContentNotFoundMessageException(MessageKeys.ERROR_FORECAST_NOT_FOUND, id);
  }

  private List<SupplyRatio> findRatios(List<ForecastingSetting> settings) {
    if (settings.isEmpty()) {
      return Collections.emptyList();
    }
    return supplyRatioRepository.findByVaccineOrderableIdIn(settings.stream()
        .map(ForecastingSetting::getOrderableId)
        .collect(Collectors.toSet()));
  }

  // The flush deletes the old rows before the new ones are inserted, which the unique
  // (forecast, orderable) pair requires. A plain flush, not a save, so the audit log doesn't
  // record the emptied draft as a change of its own.
  private Forecast emptyDraft(Forecast draft, int catchment) {
    if (ForecastStatus.REJECTED == draft.getStatus()) {
      draft.reopen(currentUserId());
    }
    draft.setCatchmentPopulation(catchment);
    draft.replaceLineItems(Collections.emptyList());
    forecastRepository.flush();
    return draft;
  }

  private Forecast newForecast(UUID facilityId, UUID programId, Integer targetYear,
      int catchment) {
    Forecast forecast = new Forecast(facilityId, programId, targetYear, catchment);
    forecast.addStatusChange(authenticationHelper.getCurrentUser().getId());
    return forecast;
  }

  private List<BasicOrderableDto> productsWithoutSetting(
      Map<UUID, BasicOrderableDto> orderablesById, List<ForecastingSetting> settings,
      List<SupplyRatio> ratios) {
    Set<UUID> covered = settings.stream()
        .map(ForecastingSetting::getOrderableId)
        .collect(Collectors.toSet());
    ratios.forEach(ratio -> covered.add(ratio.getSupplyOrderableId()));

    List<BasicOrderableDto> withoutSetting = new ArrayList<>();
    orderablesById.forEach((id, orderable) -> {
      if (!covered.contains(id)) {
        withoutSetting.add(orderable);
      }
    });
    withoutSetting.sort(Comparator.comparing(BasicOrderableDto::getProductCode,
        Comparator.nullsLast(Comparator.naturalOrder())));
    return withoutSetting;
  }

  private int resolveCatchmentPopulation(Integer fromRequest, FacilityDto facility) {
    Object value = fromRequest;
    if (null == value && null != facility.getExtraData()) {
      value = facility.getExtraData().get(CATCHMENT_POPULATION);
    }
    if (null == value) {
      throw new ValidationMessageException(
          MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_REQUIRED);
    }

    Integer catchment = parseWholeNumber(value);
    if (null == catchment || catchment < 0) {
      throw new ValidationMessageException(
          new Message(MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_INVALID,
              asGiven(value)));
    }
    return catchment;
  }

  // JSON decimals arrive as Double, whose toString switches to an exponent from 10^7.
  private String asGiven(Object value) {
    return value instanceof Double || value instanceof Float
        ? BigDecimal.valueOf(((Number) value).doubleValue()).toPlainString()
        : String.valueOf(value);
  }

  // Extra data is free-form JSON, so the value may be a number or a string.
  private Integer parseWholeNumber(Object value) {
    try {
      return new BigDecimal(value.toString().trim()).intValueExact();
    } catch (NumberFormatException | ArithmeticException ex) {
      return null;
    }
  }

  private <R> R findResource(UUID id, Function<UUID, R> finder, String errorMessage) {
    return Optional
        .ofNullable(finder.apply(id))
        .orElseThrow(() -> new ContentNotFoundMessageException(errorMessage, id));
  }

}
