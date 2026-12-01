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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.openlmis.buq.builder.FacilityDtoDataBuilder;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.builder.ForecastingSettingDataBuilder;
import org.openlmis.buq.builder.OrderableDtoDataBuilder;
import org.openlmis.buq.builder.ProgramDtoDataBuilder;
import org.openlmis.buq.builder.SupplyRatioDataBuilder;
import org.openlmis.buq.builder.UserDtoDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastLineItemType;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastingSetting;
import org.openlmis.buq.domain.forecasting.SupplyRatio;
import org.openlmis.buq.domain.forecasting.SupplyRatioType;
import org.openlmis.buq.dto.referencedata.BasicOrderableDto;
import org.openlmis.buq.dto.referencedata.FacilityDto;
import org.openlmis.buq.dto.referencedata.ProgramDto;
import org.openlmis.buq.dto.referencedata.UserDto;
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
import org.springframework.context.support.ResourceBundleMessageSource;

@SuppressWarnings({"PMD.TooManyMethods", "PMD.ExcessiveImports"})
@RunWith(MockitoJUnitRunner.class)
public class ForecastServiceTest {

  private static final int TARGET_YEAR = 2027;
  private static final int CATCHMENT = 100000;

  @Mock
  private ForecastRepository forecastRepository;

  @Mock
  private ForecastingSettingRepository forecastingSettingRepository;

  @Mock
  private SupplyRatioRepository supplyRatioRepository;

  @Mock
  private FacilityReferenceDataService facilityReferenceDataService;

  @Mock
  private ProgramReferenceDataService programReferenceDataService;

  @Mock
  private OrderableReferenceDataService orderableReferenceDataService;

  @Mock
  private FacilitySupportsProgramHelper facilitySupportsProgramHelper;

  @Mock
  private AuthenticationHelper authenticationHelper;

  @Spy
  private ForecastCalculator forecastCalculator = new ForecastCalculator();

  @InjectMocks
  private ForecastService forecastService;

  private final ProgramDto program = new ProgramDtoDataBuilder().buildAsDto();
  private final UserDto user = new UserDtoDataBuilder().buildAsDto();
  private FacilityDto facility;

  private final BasicOrderableDto vaccine = orderable("V-1", 20);
  private final BasicOrderableDto otherVaccine = orderable("V-2", 10);
  private final BasicOrderableDto syringe = orderable("S-1", 1);
  private final BasicOrderableDto unconfigured = orderable("U-1", 1);

  @Before
  public void setUp() {
    facility = new FacilityDtoDataBuilder().buildAsDto();
  }

  @Test
  public void shouldCreateDraftWithVaccineAndSupplyLineItems() {
    givenFacilityAndProgram();
    givenProgramProducts(Arrays.asList(vaccine, syringe),
        Collections.singletonList(setting(vaccine)),
        Collections.singletonList(ratio(vaccine, syringe)));
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    PreparedForecast prepared = prepare(CATCHMENT);

    Forecast forecast = prepared.getForecast();
    assertThat(forecast.getStatus()).isEqualTo(ForecastStatus.DRAFT);
    assertThat(forecast.getFacilityId()).isEqualTo(facility.getId());
    assertThat(forecast.getProgramId()).isEqualTo(program.getId());
    assertThat(forecast.getTargetYear()).isEqualTo(TARGET_YEAR);
    assertThat(forecast.getCatchmentPopulation()).isEqualTo(CATCHMENT);
    assertThat(forecast.getLineItems()).extracting(ForecastLineItem::getType)
        .containsExactly(ForecastLineItemType.VACCINE, ForecastLineItemType.SUPPLY);
    // segment 3.5 %, coverage 95 %, wastage 5 %, one dose, one month's buffer
    ForecastLineItem vaccineItem = forecast.getLineItems().get(0);
    assertThat(vaccineItem.getOrderableId()).isEqualTo(vaccine.getId());
    assertThat(vaccineItem.getTargetPopulation()).isEqualTo(3500);
    assertThat(vaccineItem.getAnnualDemand()).isEqualTo(3500);
    assertThat(vaccineItem.getBufferStock()).isEqualTo(292);
    assertThat(vaccineItem.getForecastedAmount()).isEqualTo(3792);
    ForecastLineItem supplyItem = forecast.getLineItems().get(1);
    assertThat(supplyItem.getOrderableId()).isEqualTo(syringe.getId());
    assertThat(supplyItem.getForecastedAmount()).isEqualTo(4210);
    assertThat(forecast.getLineItems()).allMatch(item -> forecast == item.getForecast());
  }

  @Test
  public void shouldUseCatchmentFromBody() {
    givenPreparableForecast();

    assertThat(prepare(CATCHMENT).getForecast().getCatchmentPopulation()).isEqualTo(CATCHMENT);
  }

  @Test
  public void shouldUseCatchmentFromFacilityExtraData() {
    facility = facilityWithCatchment(12000);
    givenPreparableForecast();

    assertThat(prepare(null).getForecast().getCatchmentPopulation()).isEqualTo(12000);
    verify(forecastCalculator).vaccineLineItem(any(ForecastingSetting.class), eq(12000));
  }

  @Test
  public void shouldPreferBodyOverExtraData() {
    facility = facilityWithCatchment(12000);
    givenPreparableForecast();

    assertThat(prepare(CATCHMENT).getForecast().getCatchmentPopulation()).isEqualTo(CATCHMENT);
  }

  @Test
  public void shouldAcceptExtraDataCatchmentAsStringOrWholeDecimal() {
    for (Object value : Arrays.asList("12000", 12000.0, " 12000 ", 12000L)) {
      facility = facilityWithCatchment(value);
      givenPreparableForecast();

      assertThat(prepare(null).getForecast().getCatchmentPopulation())
          .as(String.valueOf(value))
          .isEqualTo(12000);
    }
  }

  @Test
  public void shouldRejectInvalidExtraDataCatchment() {
    for (Object value : Arrays.asList(12000.5, -1, "abc", "", 3000000000L, true)) {
      facility = facilityWithCatchment(value);
      givenFacilityAndProgram();

      assertThatThrownBy(() -> prepare(null))
          .as(String.valueOf(value))
          .isInstanceOf(ValidationMessageException.class)
          .hasMessageContaining(MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_INVALID);
    }
    verify(forecastRepository, never()).save(any(Forecast.class));
  }

  @Test
  public void shouldShowInvalidExtraDataCatchmentAsGiven() {
    ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    messageSource.setBasename("messages");
    Object[][] shownAs = {
        {12000.5, "12000.5"}, {12000000.5, "12000000.5"}, {3000000000L, "3000000000"}};
    for (Object[] value : shownAs) {
      facility = facilityWithCatchment(value[0]);
      givenFacilityAndProgram();

      Throwable thrown = catchThrowable(() -> prepare(null));

      assertThat(((ValidationMessageException) thrown).asMessage()
          .localMessage(messageSource, Locale.ENGLISH).asMessage())
          .contains("Invalid catchmentPopulation: " + value[1] + ".");
    }
  }

  @Test
  public void shouldRejectNegativeCatchmentFromBody() {
    givenFacilityAndProgram();

    assertThatThrownBy(() -> prepare(-1))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_INVALID);
  }

  @Test
  public void shouldRequireCatchmentWhenNeitherGiven() {
    givenFacilityAndProgram();
    assertThatThrownBy(() -> prepare(null))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_REQUIRED);

    facility.setExtraData(Collections.singletonMap("other", "1"));
    assertThatThrownBy(() -> prepare(null))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FORECAST_CATCHMENT_POPULATION_REQUIRED);
    verify(forecastRepository, never()).save(any(Forecast.class));
  }

  @Test
  public void shouldThrowWhenFacilityNotFound() {
    when(facilityReferenceDataService.findOne(facility.getId())).thenReturn(null);

    assertThatThrownBy(() -> prepare(CATCHMENT))
        .isInstanceOf(ContentNotFoundMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FACILITY_NOT_FOUND);
  }

  @Test
  public void shouldThrowWhenProgramNotFound() {
    when(facilityReferenceDataService.findOne(facility.getId())).thenReturn(facility);
    when(programReferenceDataService.findOne(program.getId())).thenReturn(null);

    assertThatThrownBy(() -> prepare(CATCHMENT))
        .isInstanceOf(ContentNotFoundMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_PROGRAM_NOT_FOUND);
  }

  @Test
  public void shouldThrowWhenFacilityDoesNotSupportProgram() {
    when(facilityReferenceDataService.findOne(facility.getId())).thenReturn(facility);
    when(programReferenceDataService.findOne(program.getId())).thenReturn(program);
    doThrow(new ValidationMessageException(MessageKeys.ERROR_FACILITY_DOES_NOT_SUPPORT_PROGRAM))
        .when(facilitySupportsProgramHelper)
        .checkIfFacilitySupportsProgram(facility, program.getId());

    assertThatThrownBy(() -> prepare(CATCHMENT))
        .isInstanceOf(ValidationMessageException.class)
        .hasMessageContaining(MessageKeys.ERROR_FACILITY_DOES_NOT_SUPPORT_PROGRAM);
    verify(forecastRepository, never()).save(any(Forecast.class));
  }

  @Test
  public void shouldNameProductsWithoutSetting() {
    givenFacilityAndProgram();
    givenProgramProducts(Arrays.asList(unconfigured, vaccine, otherVaccine),
        Collections.singletonList(setting(vaccine)), Collections.emptyList());
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    PreparedForecast prepared = prepare(CATCHMENT);

    assertThat(prepared.getProductsWithoutSetting()).extracting(BasicOrderableDto::getProductCode)
        .containsExactly("U-1", "V-2");
  }

  @Test
  public void shouldNotReportSuppliesAsProductsWithoutSetting() {
    givenFacilityAndProgram();
    givenProgramProducts(Arrays.asList(vaccine, syringe, unconfigured),
        Collections.singletonList(setting(vaccine)),
        Collections.singletonList(ratio(vaccine, syringe)));
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    PreparedForecast prepared = prepare(CATCHMENT);

    assertThat(prepared.getProductsWithoutSetting()).extracting(BasicOrderableDto::getProductCode)
        .containsExactly("U-1");
  }

  @Test
  public void shouldIgnoreSettingsForOrderablesOutsideProgram() {
    givenFacilityAndProgram();
    ForecastingSetting outside = new ForecastingSettingDataBuilder()
        .withProgramId(program.getId())
        .build();
    givenProgramProducts(Collections.singletonList(vaccine),
        Arrays.asList(setting(vaccine), outside), Collections.emptyList());
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    PreparedForecast prepared = prepare(CATCHMENT);

    assertThat(prepared.getForecast().getLineItems()).extracting(ForecastLineItem::getOrderableId)
        .containsExactly(vaccine.getId());
    assertThat(prepared.getProductsWithoutSetting()).isEmpty();
  }

  @Test
  public void shouldOrderVaccineLineItemsByOrderableId() {
    givenFacilityAndProgram();
    givenProgramProducts(Arrays.asList(vaccine, otherVaccine),
        Arrays.asList(setting(vaccine), setting(otherVaccine)), Collections.emptyList());
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    List<UUID> ids = prepare(CATCHMENT).getForecast().getLineItems().stream()
        .map(ForecastLineItem::getOrderableId)
        .collect(Collectors.toList());

    assertThat(ids).hasSize(2).isSorted();
  }

  @Test
  public void shouldReplaceLineItemsOfExistingDraft() {
    givenFacilityAndProgram();
    givenProgramProducts(Collections.singletonList(vaccine),
        Collections.singletonList(setting(vaccine)), Collections.emptyList());
    Forecast existing = new ForecastDataBuilder()
        .withFacilityId(facility.getId())
        .withProgramId(program.getId())
        .withTargetYear(TARGET_YEAR)
        .withCatchmentPopulation(1)
        .withLineItem(new ForecastLineItemDataBuilder().withOrderableId(vaccine.getId()).build())
        .build();
    List<String> writes = new ArrayList<>();
    when(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
        facility.getId(), program.getId(), TARGET_YEAR)).thenReturn(Optional.of(existing));
    doAnswer(invocation -> writes.add("flush:" + existing.getLineItems().size()))
        .when(forecastRepository).flush();
    when(forecastRepository.save(any(Forecast.class))).thenAnswer(invocation -> {
      Forecast saved = invocation.getArgument(0);
      writes.add("save:" + saved.getLineItems().size());
      return saved;
    });

    Forecast forecast = prepare(CATCHMENT).getForecast();

    assertThat(forecast.getId()).isEqualTo(existing.getId());
    assertThat(forecast.getCatchmentPopulation()).isEqualTo(CATCHMENT);
    assertThat(forecast.getLineItems()).hasSize(1);
    assertThat(forecast.getLineItems().get(0).getTargetPopulation()).isEqualTo(3500);
    // the emptied draft is flushed, not saved, so the audit log gets one change per prepare
    assertThat(writes).containsExactly("flush:0", "save:1", "flush:1");
    assertThat(forecast.getStatusChanges()).isEmpty();
  }

  @Test
  public void shouldReprepareRejectedForecastAsDraft() {
    givenFacilityAndProgram();
    givenProgramProducts(Collections.singletonList(vaccine),
        Collections.singletonList(setting(vaccine)), Collections.emptyList());
    Forecast rejected = new ForecastDataBuilder()
        .withFacilityId(facility.getId())
        .withProgramId(program.getId())
        .withTargetYear(TARGET_YEAR)
        .withStatus(ForecastStatus.REJECTED)
        .withSupervisoryNodeId(null)
        .withCatchmentPopulation(1)
        .withLineItem(new ForecastLineItemDataBuilder().withOrderableId(vaccine.getId()).build())
        .build();
    when(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
        facility.getId(), program.getId(), TARGET_YEAR)).thenReturn(Optional.of(rejected));
    givenCurrentUser();
    givenSaveReturnsArgument();

    Forecast forecast = prepare(CATCHMENT).getForecast();

    assertThat(forecast.getId()).isEqualTo(rejected.getId());
    assertThat(forecast.getStatus()).isEqualTo(ForecastStatus.DRAFT);
    assertThat(forecast.getStatusChanges()).hasSize(1);
    assertThat(forecast.getStatusChanges().get(0).getStatus()).isEqualTo(ForecastStatus.DRAFT);
    assertThat(forecast.getStatusChanges().get(0).getAuthorId()).isEqualTo(user.getId());
    assertThat(forecast.getCatchmentPopulation()).isEqualTo(CATCHMENT);
    assertThat(forecast.getLineItems()).hasSize(1);
    assertThat(forecast.getLineItems().get(0).getTargetPopulation()).isEqualTo(3500);
    verify(forecastRepository).save(forecast);
  }

  @Test
  public void shouldRejectPrepareWhenForecastIsNeitherDraftNorRejected() {
    for (ForecastStatus status : ForecastStatus.values()) {
      if (ForecastStatus.DRAFT == status || ForecastStatus.REJECTED == status) {
        continue;
      }
      givenFacilityAndProgram();
      when(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
          facility.getId(), program.getId(), TARGET_YEAR))
          .thenReturn(Optional.of(new ForecastDataBuilder().withStatus(status).build()));

      assertThatThrownBy(() -> prepare(CATCHMENT))
          .as(status.name())
          .isInstanceOf(ValidationMessageException.class)
          .hasMessageContaining(MessageKeys.ERROR_FORECAST_NOT_DRAFT);
    }
    verify(forecastRepository, never()).save(any(Forecast.class));
  }

  @Test
  public void shouldRecordDraftStatusChangeOnCreate() {
    givenPreparableForecast();

    Forecast forecast = prepare(CATCHMENT).getForecast();

    assertThat(forecast.getStatusChanges()).hasSize(1);
    assertThat(forecast.getStatusChanges().get(0).getStatus()).isEqualTo(ForecastStatus.DRAFT);
    assertThat(forecast.getStatusChanges().get(0).getAuthorId()).isEqualTo(user.getId());
  }

  // The audit log records save(..) only; saveAndFlush(..) would leave the forecast unaudited.
  @Test
  public void shouldSaveThroughTheAuditedSaveAndThenFlush() {
    givenPreparableForecast();

    prepare(CATCHMENT);

    InOrder order = inOrder(forecastRepository);
    order.verify(forecastRepository).save(any(Forecast.class));
    order.verify(forecastRepository).flush();
    verify(forecastRepository, never()).saveAndFlush(any(Forecast.class));
  }

  @Test
  public void shouldSearchOrderablesByProgramCode() {
    givenPreparableForecast();

    prepare(CATCHMENT);

    ArgumentCaptor<RequestParameters> captor = ArgumentCaptor.forClass(RequestParameters.class);
    verify(orderableReferenceDataService).findAll(captor.capture());
    Map<String, List<String>> parameters = new HashMap<>();
    captor.getValue().forEach(entry -> parameters.put(entry.getKey(), entry.getValue()));
    assertThat(parameters).containsOnly(
        entry("program", Collections.singletonList("em")));
  }

  @Test
  public void shouldNotLookUpRatiosWhenProgramHasNoSettings() {
    givenFacilityAndProgram();
    when(orderableReferenceDataService.findAll(any(RequestParameters.class)))
        .thenReturn(Collections.singletonList(unconfigured));
    when(forecastingSettingRepository.findByProgramId(program.getId()))
        .thenReturn(Collections.emptyList());
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();

    PreparedForecast prepared = prepare(CATCHMENT);

    assertThat(prepared.getForecast().getLineItems()).isEmpty();
    verify(supplyRatioRepository, never()).findByVaccineOrderableIdIn(anyCollection());
  }

  private PreparedForecast prepare(Integer catchment) {
    return forecastService.prepare(facility.getId(), program.getId(), TARGET_YEAR, catchment);
  }

  private void givenPreparableForecast() {
    givenFacilityAndProgram();
    givenProgramProducts(Collections.singletonList(vaccine),
        Collections.singletonList(setting(vaccine)), Collections.emptyList());
    givenNoExistingForecast();
    givenCurrentUser();
    givenSaveReturnsArgument();
  }

  private void givenFacilityAndProgram() {
    when(facilityReferenceDataService.findOne(facility.getId())).thenReturn(facility);
    when(programReferenceDataService.findOne(program.getId())).thenReturn(program);
  }

  private void givenProgramProducts(List<BasicOrderableDto> orderables,
      List<ForecastingSetting> settings, List<SupplyRatio> ratios) {
    when(orderableReferenceDataService.findAll(any(RequestParameters.class)))
        .thenReturn(orderables);
    when(forecastingSettingRepository.findByProgramId(program.getId())).thenReturn(settings);
    when(supplyRatioRepository.findByVaccineOrderableIdIn(anyCollection())).thenReturn(ratios);
  }

  private void givenNoExistingForecast() {
    when(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
        facility.getId(), program.getId(), TARGET_YEAR)).thenReturn(Optional.empty());
  }

  private void givenCurrentUser() {
    when(authenticationHelper.getCurrentUser()).thenReturn(user);
  }

  private void givenSaveReturnsArgument() {
    when(forecastRepository.save(any(Forecast.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  private FacilityDto facilityWithCatchment(Object value) {
    Map<String, Object> extraData = new HashMap<>();
    extraData.put("catchmentPopulation", value);
    return new FacilityDtoDataBuilder().withId(facility.getId()).withExtraData(extraData)
        .buildAsDto();
  }

  private ForecastingSetting setting(BasicOrderableDto orderable) {
    return new ForecastingSettingDataBuilder()
        .withProgramId(program.getId())
        .withOrderableId(orderable.getId())
        .build();
  }

  private SupplyRatio ratio(BasicOrderableDto vaccineOrderable, BasicOrderableDto supply) {
    return new SupplyRatioDataBuilder()
        .withVaccineOrderableId(vaccineOrderable.getId())
        .withSupplyOrderableId(supply.getId())
        .withType(SupplyRatioType.DOSE)
        .withRatio(new BigDecimal("1.1100"))
        .build();
  }

  private static BasicOrderableDto orderable(String productCode, long netContent) {
    return new OrderableDtoDataBuilder()
        .withProductCode(productCode)
        .withNetContent(netContent)
        .buildAsDto();
  }

}
