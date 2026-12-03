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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.APPROVED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.AUTHORIZED;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.DRAFT;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.IN_APPROVAL;
import static org.openlmis.buq.domain.forecasting.ForecastStatus.SUBMITTED;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import javax.persistence.EntityManager;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.Before;
import org.junit.Test;
import org.openlmis.buq.builder.ForecastDataBuilder;
import org.openlmis.buq.builder.ForecastLineItemDataBuilder;
import org.openlmis.buq.builder.PopulationSegmentDataBuilder;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastLineItem;
import org.openlmis.buq.domain.forecasting.ForecastLineItemType;
import org.openlmis.buq.domain.forecasting.PopulationSegment;
import org.openlmis.buq.repository.BaseCrudRepositoryIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.repository.CrudRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@SuppressWarnings("PMD.TooManyMethods")
public class ForecastRepositoryIntegrationTest extends
    BaseCrudRepositoryIntegrationTest<Forecast> {

  @Autowired
  private ForecastRepository forecastRepository;

  @Autowired
  private PopulationSegmentRepository populationSegmentRepository;

  @Autowired
  private EntityManager entityManager;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private PlatformTransactionManager transactionManager;

  private PopulationSegment segment;

  @Override
  public CrudRepository<Forecast, UUID> getRepository() {
    return forecastRepository;
  }

  @Override
  public Forecast generateInstance() {
    return new ForecastDataBuilder().buildAsNew();
  }

  @Before
  public void setUp() {
    segment = populationSegmentRepository.saveAndFlush(
        new PopulationSegmentDataBuilder().buildAsNew());
  }

  @Test
  public void shouldSaveForecastWithLineItemsAndStatusChangeInOneSave() {
    Forecast forecast = new ForecastDataBuilder()
        .withLineItem(vaccineLineItem())
        .withLineItem(new ForecastLineItemDataBuilder().asSupply().buildAsNew())
        .buildAsNew();
    forecast.addStatusChange(UUID.randomUUID());

    UUID id = forecastRepository.save(forecast).getId();
    forecastRepository.flush();
    entityManager.clear();

    Forecast found = forecastRepository.findById(id).get();
    assertThat(forecastRepository.findAllWithoutSnapshots(PageRequest.of(0, Integer.MAX_VALUE))
        .map(Forecast::getId)
        .getContent()).doesNotContain(id);
    List<ForecastLineItemType> types = found.getLineItems().stream()
        .map(ForecastLineItem::getType)
        .collect(Collectors.toList());
    assertThat(types).containsExactlyInAnyOrder(
        ForecastLineItemType.VACCINE, ForecastLineItemType.SUPPLY);
    assertThat(found.getLineItems()).allMatch(item -> found.equals(item.getForecast()));
    assertThat(found.getStatusChanges()).hasSize(1);
    assertThat(found.getStatusChanges().get(0).getForecast()).isEqualTo(found);
    assertThat(found.getStatusChanges().get(0).getOccurredDate()).isNotNull();
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowDuplicateFacilityProgramAndYear() {
    Forecast forecast1 = generateInstance();
    Forecast forecast2 = new ForecastDataBuilder()
        .withFacilityId(forecast1.getFacilityId())
        .withProgramId(forecast1.getProgramId())
        .withTargetYear(forecast1.getTargetYear())
        .buildAsNew();

    forecastRepository.saveAndFlush(forecast1);
    forecastRepository.saveAndFlush(forecast2);
  }

  @Test
  public void shouldAllowSameFacilityAndProgramForAnotherYear() {
    Forecast forecast1 = forecastRepository.saveAndFlush(generateInstance());
    Forecast forecast2 = forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withFacilityId(forecast1.getFacilityId())
        .withProgramId(forecast1.getProgramId())
        .withTargetYear(forecast1.getTargetYear() + 1)
        .buildAsNew());

    assertThat(forecastRepository.existsById(forecast2.getId())).isTrue();
  }

  @Test
  public void shouldFindByFacilityProgramAndYear() {
    Forecast forecast = forecastRepository.saveAndFlush(generateInstance());

    assertThat(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
        forecast.getFacilityId(), forecast.getProgramId(), forecast.getTargetYear()))
        .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(forecast.getId()));
  }

  @Test
  public void shouldNotFindForecastOfAnotherYear() {
    Forecast forecast = forecastRepository.saveAndFlush(generateInstance());

    assertThat(forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(
        forecast.getFacilityId(), forecast.getProgramId(), forecast.getTargetYear() + 1))
        .isEmpty();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void shouldLockFoundForecastUntilTransactionEnds() {
    UUID id = UUID.randomUUID();
    UUID facilityId = UUID.randomUUID();
    UUID programId = UUID.randomUUID();
    jdbcTemplate.update("INSERT INTO buq.forecasts (id, facilityId, programId, targetYear, "
        + "status, catchmentPopulation) VALUES (?, ?, ?, 2027, 'DRAFT', 1000)",
        id, facilityId, programId);
    ExecutorService otherConnection = Executors.newSingleThreadExecutor();

    try {
      Throwable lockAttempt = new TransactionTemplate(transactionManager).execute(status -> {
        forecastRepository.findByFacilityIdAndProgramIdAndTargetYear(facilityId, programId, 2027);
        return catchThrowable(() -> otherConnection.submit(() -> jdbcTemplate.queryForList(
            "SELECT id FROM buq.forecasts WHERE id = ? FOR UPDATE NOWAIT", id)).get());
      });

      assertThat(lockAttempt)
          .isInstanceOf(ExecutionException.class)
          .hasStackTraceContaining("could not obtain lock");
    } finally {
      otherConnection.shutdown();
      jdbcTemplate.update("DELETE FROM buq.forecasts WHERE id = ?", id);
      // without a test transaction, setUp's segment was committed too
      jdbcTemplate.update("DELETE FROM buq.population_segments WHERE id = ?", segment.getId());
    }
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void shouldLockForecastFoundByIdUntilTransactionEnds() {
    UUID id = UUID.randomUUID();
    jdbcTemplate.update("INSERT INTO buq.forecasts (id, facilityId, programId, targetYear, "
        + "status, catchmentPopulation) VALUES (?, ?, ?, 2027, 'DRAFT', 1000)",
        id, UUID.randomUUID(), UUID.randomUUID());
    ExecutorService otherConnection = Executors.newSingleThreadExecutor();

    try {
      Throwable lockAttempt = new TransactionTemplate(transactionManager).execute(status -> {
        forecastRepository.findLockedById(id);
        return catchThrowable(() -> otherConnection.submit(() -> jdbcTemplate.queryForList(
            "SELECT id FROM buq.forecasts WHERE id = ? FOR UPDATE NOWAIT", id)).get());
      });

      assertThat(lockAttempt)
          .isInstanceOf(ExecutionException.class)
          .hasStackTraceContaining("could not obtain lock");
    } finally {
      otherConnection.shutdown();
      jdbcTemplate.update("DELETE FROM buq.forecasts WHERE id = ?", id);
      // without a test transaction, setUp's segment was committed too
      jdbcTemplate.update("DELETE FROM buq.population_segments WHERE id = ?", segment.getId());
    }
  }

  @Test
  public void shouldSearchByFacility() {
    Forecast match = saveForecast(new ForecastDataBuilder());
    saveForecast(new ForecastDataBuilder().withProgramId(match.getProgramId()));

    assertThat(search(new ForecastSearchParams(match.getFacilityId(), null, null, null)))
        .containsExactly(match.getId());
  }

  @Test
  public void shouldSearchByProgram() {
    Forecast match = saveForecast(new ForecastDataBuilder());
    saveForecast(new ForecastDataBuilder().withFacilityId(match.getFacilityId()));

    assertThat(search(new ForecastSearchParams(null, match.getProgramId(), null, null)))
        .containsExactly(match.getId());
  }

  @Test
  public void shouldSearchByTargetYear() {
    Forecast match = saveForecast(new ForecastDataBuilder().withTargetYear(2031));
    saveForecast(new ForecastDataBuilder()
        .withFacilityId(match.getFacilityId())
        .withProgramId(match.getProgramId())
        .withTargetYear(2032));

    assertThat(search(new ForecastSearchParams(
        match.getFacilityId(), match.getProgramId(), 2031, null)))
        .containsExactly(match.getId());
  }

  @Test
  public void shouldSearchByStatuses() {
    UUID programId = UUID.randomUUID();
    Forecast draft = saveForecast(new ForecastDataBuilder()
        .withProgramId(programId).withStatus(DRAFT));
    Forecast approved = saveForecast(new ForecastDataBuilder()
        .withProgramId(programId).withStatus(APPROVED));
    saveForecast(new ForecastDataBuilder().withProgramId(programId).withStatus(SUBMITTED));

    assertThat(search(new ForecastSearchParams(null, programId, null,
        EnumSet.of(DRAFT, APPROVED))))
        .containsExactlyInAnyOrder(draft.getId(), approved.getId());
  }

  @Test
  public void shouldSearchByAllParams() {
    Forecast match = saveForecast(new ForecastDataBuilder()
        .withTargetYear(2031).withStatus(SUBMITTED));
    saveForecast(new ForecastDataBuilder()
        .withFacilityId(match.getFacilityId())
        .withProgramId(match.getProgramId())
        .withTargetYear(2032)
        .withStatus(SUBMITTED));

    assertThat(search(new ForecastSearchParams(match.getFacilityId(), match.getProgramId(),
        2031, EnumSet.of(SUBMITTED))))
        .containsExactly(match.getId());
  }

  @Test
  public void shouldReturnAllWhenParamsEmpty() {
    Forecast first = saveForecast(new ForecastDataBuilder());
    Forecast second = saveForecast(new ForecastDataBuilder());

    assertThat(search(new ForecastSearchParams(null, null, null, Collections.emptySet())))
        .contains(first.getId(), second.getId());
  }

  @Test
  public void shouldRestrictSearchToProgramFacilityPairs() {
    UUID programA = UUID.randomUUID();
    UUID programB = UUID.randomUUID();
    UUID facilityX = UUID.randomUUID();
    UUID facilityY = UUID.randomUUID();
    final Forecast programAtX = saveForecast(new ForecastDataBuilder()
        .withProgramId(programA).withFacilityId(facilityX));
    final Forecast programAtY = saveForecast(new ForecastDataBuilder()
        .withProgramId(programA).withFacilityId(facilityY));
    saveForecast(new ForecastDataBuilder().withProgramId(programB).withFacilityId(facilityX));
    Set<Pair<UUID, UUID>> pairs = new HashSet<>();
    pairs.add(new ImmutablePair<>(programA, facilityX));
    pairs.add(new ImmutablePair<>(programA, facilityY));

    Page<Forecast> page = forecastRepository.search(
        new ForecastSearchParams(null, null, null, null), pairs, PageRequest.of(0, 10));

    assertThat(ids(page)).containsExactlyInAnyOrder(programAtX.getId(), programAtY.getId());
    assertThat(page.getTotalElements()).isEqualTo(2);
  }

  @Test
  public void shouldMatchEachPairOnItsOwnAcrossPrograms() {
    final UUID programA = UUID.randomUUID();
    final UUID programB = UUID.randomUUID();
    final UUID facilityX = UUID.randomUUID();
    final UUID facilityY = UUID.randomUUID();
    final Forecast programAtX = saveForecast(new ForecastDataBuilder()
        .withProgramId(programA).withFacilityId(facilityX));
    final Forecast otherAtY = saveForecast(new ForecastDataBuilder()
        .withProgramId(programB).withFacilityId(facilityY));
    saveForecast(new ForecastDataBuilder().withProgramId(programA).withFacilityId(facilityY));
    saveForecast(new ForecastDataBuilder().withProgramId(programB).withFacilityId(facilityX));
    Set<Pair<UUID, UUID>> pairs = new HashSet<>();
    pairs.add(new ImmutablePair<>(programA, facilityX));
    pairs.add(new ImmutablePair<>(programB, facilityY));

    Page<Forecast> page = forecastRepository.search(
        new ForecastSearchParams(null, null, null, null), pairs, PageRequest.of(0, 10));

    assertThat(ids(page)).containsExactlyInAnyOrder(programAtX.getId(), otherAtY.getId());
  }

  @Test
  public void shouldMatchEachApprovablePairOnItsOwnAcrossPrograms() {
    final UUID programA = UUID.randomUUID();
    final UUID programB = UUID.randomUUID();
    final UUID nodeX = UUID.randomUUID();
    final UUID nodeY = UUID.randomUUID();
    final Forecast programAtX = saveForecast(atNode(programA, nodeX).withStatus(AUTHORIZED));
    final Forecast otherAtY = saveForecast(atNode(programB, nodeY).withStatus(AUTHORIZED));
    saveForecast(atNode(programA, nodeY).withStatus(AUTHORIZED));
    saveForecast(atNode(programB, nodeX).withStatus(AUTHORIZED));
    Set<Pair<UUID, UUID>> pairs = new HashSet<>();
    pairs.add(new ImmutablePair<>(programA, nodeX));
    pairs.add(new ImmutablePair<>(programB, nodeY));

    Page<Forecast> page = forecastRepository.searchApprovable(pairs, PageRequest.of(0, 10));

    assertThat(ids(page)).containsExactlyInAnyOrder(programAtX.getId(), otherAtY.getId());
  }

  @Test
  public void shouldReturnEmptyPageForEmptyPairs() {
    saveForecast(new ForecastDataBuilder());

    Page<Forecast> page = forecastRepository.search(
        new ForecastSearchParams(null, null, null, null), Collections.emptySet(),
        PageRequest.of(0, 10));

    assertThat(page.getContent()).isEmpty();
    assertThat(page.getTotalElements()).isZero();
  }

  @Test
  public void shouldPageSearchResults() {
    UUID programId = UUID.randomUUID();
    for (int year = 2030; year < 2033; year++) {
      saveForecast(new ForecastDataBuilder().withProgramId(programId).withTargetYear(year));
    }
    ForecastSearchParams params = new ForecastSearchParams(null, programId, null, null);

    Page<Forecast> first = forecastRepository.search(params, PageRequest.of(0, 2));
    Page<Forecast> second = forecastRepository.search(params, PageRequest.of(1, 2));

    assertThat(first.getTotalElements()).isEqualTo(3);
    assertThat(first.getContent()).hasSize(2);
    assertThat(second.getContent()).hasSize(1);
    assertThat(ids(first)).doesNotContainAnyElementsOf(ids(second));
  }

  @Test
  public void shouldFindApprovableByProgramNodePairs() {
    UUID programId = UUID.randomUUID();
    UUID nodeId = UUID.randomUUID();
    final Forecast authorized = saveForecast(atNode(programId, nodeId).withStatus(AUTHORIZED));
    final Forecast inApproval = saveForecast(atNode(programId, nodeId).withStatus(IN_APPROVAL));
    saveForecast(atNode(programId, nodeId).withStatus(DRAFT));
    saveForecast(atNode(programId, nodeId).withStatus(APPROVED));
    saveForecast(atNode(programId, UUID.randomUUID()).withStatus(AUTHORIZED));
    saveForecast(atNode(UUID.randomUUID(), nodeId).withStatus(AUTHORIZED));

    Page<Forecast> page = forecastRepository.searchApprovable(
        Collections.singleton(new ImmutablePair<>(programId, nodeId)), PageRequest.of(0, 10));

    assertThat(ids(page)).containsExactlyInAnyOrder(authorized.getId(), inApproval.getId());
    assertThat(page.getTotalElements()).isEqualTo(2);
  }

  @Test
  public void shouldReturnEmptyApprovablePageForEmptyPairs() {
    saveForecast(new ForecastDataBuilder().withStatus(AUTHORIZED));

    Page<Forecast> page = forecastRepository.searchApprovable(
        Collections.emptySet(), PageRequest.of(0, 10));

    assertThat(page.getContent()).isEmpty();
    assertThat(page.getTotalElements()).isZero();
  }

  @Test
  public void shouldReplaceLineItemsWithSameOrderablesWhenFlushedBetween() {
    UUID orderableId = UUID.randomUUID();
    UUID id = forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(supply(orderableId, 10))
        .buildAsNew()).getId();
    entityManager.clear();
    Forecast found = forecastRepository.findById(id).get();

    found.replaceLineItems(Collections.emptyList());
    forecastRepository.flush();
    found.replaceLineItems(Collections.singletonList(supply(orderableId, 20)));
    forecastRepository.saveAndFlush(found);
    entityManager.clear();

    List<ForecastLineItem> lineItems = forecastRepository.findById(id).get().getLineItems();
    assertThat(lineItems).hasSize(1);
    assertThat(lineItems.get(0).getOrderableId()).isEqualTo(orderableId);
    assertThat(lineItems.get(0).getForecastedAmount()).isEqualTo(20);
  }

  // Hibernate flushes inserts before orphan deletes, so the new row meets the old one.
  @Test(expected = DataIntegrityViolationException.class)
  public void shouldViolateUniqueOrderableWhenReplacedInOneFlush() {
    UUID orderableId = UUID.randomUUID();
    UUID id = forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(supply(orderableId, 10))
        .buildAsNew()).getId();
    entityManager.clear();
    Forecast found = forecastRepository.findById(id).get();

    found.replaceLineItems(Collections.singletonList(supply(orderableId, 20)));
    forecastRepository.saveAndFlush(found);
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowNegativeCatchmentPopulation() {
    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withCatchmentPopulation(-1)
        .buildAsNew());
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowSupplyRowWithSegment() {
    ForecastLineItem supply = new ForecastLineItemDataBuilder().asSupply().buildAsNew();
    supply.setPopulationSegment(segment);

    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(supply)
        .buildAsNew());
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowVaccineRowWithoutTargetPopulation() {
    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(new ForecastLineItemDataBuilder()
            .withPopulationSegment(segment)
            .withTargetPopulation(null)
            .buildAsNew())
        .buildAsNew());
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowNegativeForecastedAmount() {
    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(new ForecastLineItemDataBuilder()
            .asSupply()
            .withForecastedAmount(-1)
            .buildAsNew())
        .buildAsNew());
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotAllowDuplicateOrderableInForecast() {
    UUID orderableId = UUID.randomUUID();

    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(new ForecastLineItemDataBuilder()
            .asSupply().withOrderableId(orderableId).buildAsNew())
        .withLineItem(new ForecastLineItemDataBuilder()
            .asSupply().withOrderableId(orderableId).buildAsNew())
        .buildAsNew());
  }

  @Test(expected = DataIntegrityViolationException.class)
  public void shouldNotDeleteSegmentUsedOnlyByLineItem() {
    forecastRepository.saveAndFlush(new ForecastDataBuilder()
        .withLineItem(vaccineLineItem())
        .buildAsNew());
    entityManager.clear();

    populationSegmentRepository.deleteById(segment.getId());
    populationSegmentRepository.flush();
  }

  @Test
  public void shouldDeleteLineItemsAndStatusChangesWithForecast() {
    Forecast forecast = new ForecastDataBuilder()
        .withLineItem(vaccineLineItem())
        .withLineItem(new ForecastLineItemDataBuilder().asSupply().buildAsNew())
        .buildAsNew();
    forecast.addStatusChange(UUID.randomUUID());
    UUID id = forecastRepository.saveAndFlush(forecast).getId();

    forecastRepository.deleteById(id);
    forecastRepository.flush();

    assertThat(countRows("buq.forecast_line_items", id)).isZero();
    assertThat(countRows("buq.forecast_status_changes", id)).isZero();
  }

  @Test
  public void shouldFindOnlyForecastsWithoutSnapshots() {
    Forecast audited = forecastRepository.save(generateInstance());
    forecastRepository.flush();
    UUID unaudited = UUID.randomUUID();
    jdbcTemplate.update("INSERT INTO buq.forecasts (id, facilityId, programId, targetYear, "
            + "status, catchmentPopulation) VALUES (?, ?, ?, 2027, 'DRAFT', 1000)",
        unaudited, UUID.randomUUID(), UUID.randomUUID());

    List<UUID> ids = forecastRepository
        .findAllWithoutSnapshots(PageRequest.of(0, Integer.MAX_VALUE))
        .map(Forecast::getId)
        .getContent();

    assertThat(ids).contains(unaudited).doesNotContain(audited.getId());
  }

  @Test
  public void shouldPrintAndHashDetachedForecast() {
    Forecast forecast = new ForecastDataBuilder()
        .withLineItem(vaccineLineItem())
        .buildAsNew();
    forecast.addStatusChange(UUID.randomUUID());
    UUID id = forecastRepository.saveAndFlush(forecast).getId();
    entityManager.clear();
    Forecast found = forecastRepository.findById(id).get();
    entityManager.detach(found);

    assertThat(found.toString()).contains(id.toString());
    assertThat(found.hashCode()).isEqualTo(found.hashCode());
  }

  @Test
  public void shouldIndexForeignKeyColumns() {
    List<String> indexes = jdbcTemplate.queryForList(
        "SELECT tablename || '(' || substring(indexdef from '\\((.*)\\)') || ')' "
            + "FROM pg_indexes WHERE schemaname = 'buq'", String.class);

    assertThat(indexes).contains(
        "forecast_status_changes(forecastid)",
        "forecast_rejection_reasons(rejectionid)");
  }

  private Forecast saveForecast(ForecastDataBuilder builder) {
    return forecastRepository.saveAndFlush(builder.buildAsNew());
  }

  private ForecastDataBuilder atNode(UUID programId, UUID nodeId) {
    return new ForecastDataBuilder().withProgramId(programId).withSupervisoryNodeId(nodeId);
  }

  private List<UUID> search(ForecastSearchParams params) {
    return ids(forecastRepository.search(params, PageRequest.of(0, 100)));
  }

  private List<UUID> ids(Page<Forecast> page) {
    return page.getContent().stream().map(Forecast::getId).collect(Collectors.toList());
  }

  private ForecastLineItem vaccineLineItem() {
    return new ForecastLineItemDataBuilder()
        .withPopulationSegment(segment)
        .buildAsNew();
  }

  private ForecastLineItem supply(UUID orderableId, int forecastedAmount) {
    return new ForecastLineItemDataBuilder()
        .asSupply()
        .withOrderableId(orderableId)
        .withForecastedAmount(forecastedAmount)
        .buildAsNew();
  }

  private Integer countRows(String table, UUID forecastId) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM " + table + " WHERE forecastId = ?", Integer.class, forecastId);
  }

}
