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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastingSetting;
import org.openlmis.buq.domain.forecasting.SupplyRatio;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.dto.referencedata.FacilityDto;
import org.openlmis.buq.dto.referencedata.ProgramDto;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastRepository;
import org.openlmis.buq.repository.forecasting.ForecastingSettingRepository;
import org.openlmis.buq.repository.forecasting.SupplyRatioRepository;
import org.openlmis.buq.service.RequestParameters;
import org.openlmis.buq.service.referencedata.FacilityReferenceDataService;
import org.openlmis.buq.service.referencedata.OrderableReferenceDataService;
import org.openlmis.buq.service.referencedata.ProgramReferenceDataService;
import org.openlmis.buq.util.AuthenticationHelper;
import org.openlmis.buq.util.FacilitySupportsProgramHelper;
import org.openlmis.buq.util.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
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

  /**
   * Creates a DRAFT forecast for the facility, program and year, or recalculates the line items
   * of an existing DRAFT. The catchment population comes from the argument or, when it is null,
   * from the facility's extra data.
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
    existing.filter(forecast -> ForecastStatus.DRAFT != forecast.getStatus())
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
