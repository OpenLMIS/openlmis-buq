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

package org.openlmis.buq.repository.forecasting.custom;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Order;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;
import org.apache.commons.lang3.tuple.Pair;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.repository.BaseCustomRepository;
import org.openlmis.buq.repository.forecasting.ForecastSearchParams;
import org.openlmis.buq.util.Pagination;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.query.QueryUtils;

public class ForecastRepositoryImpl extends BaseCustomRepository<Forecast>
    implements ForecastRepositoryCustom {

  private static final String ID = "id";
  private static final String CREATED_DATE = "createdDate";
  private static final String FACILITY_ID = "facilityId";
  private static final String PROGRAM_ID = "programId";
  private static final String TARGET_YEAR = "targetYear";
  private static final String STATUS = "status";
  private static final String SUPERVISORY_NODE_ID = "supervisoryNodeId";

  @Override
  public Page<Forecast> search(ForecastSearchParams params, Pageable pageable) {
    return findPage((builder, root) -> matching(builder, root, params), pageable);
  }

  @Override
  public Page<Forecast> search(ForecastSearchParams params,
      Set<Pair<UUID, UUID>> programFacilityPairs, Pageable pageable) {
    if (programFacilityPairs.isEmpty()) {
      return Pagination.getPage(Collections.emptyList(), pageable, 0);
    }

    return findPage((builder, root) -> builder.and(matching(builder, root, params),
        inProgramPairs(builder, root, FACILITY_ID, programFacilityPairs)), pageable);
  }

  @Override
  public Page<Forecast> searchApprovable(Set<Pair<UUID, UUID>> programNodePairs,
      Pageable pageable) {
    if (programNodePairs.isEmpty()) {
      return Pagination.getPage(Collections.emptyList(), pageable, 0);
    }

    return findPage((builder, root) -> builder.and(
        root.get(STATUS).in(ForecastStatus.AUTHORIZED, ForecastStatus.IN_APPROVAL),
        inProgramPairs(builder, root, SUPERVISORY_NODE_ID, programNodePairs)), pageable);
  }

  private Predicate matching(CriteriaBuilder builder, Root<Forecast> root,
      ForecastSearchParams params) {
    Predicate predicate = builder.conjunction();
    predicate = addEqualFilter(predicate, builder, root, FACILITY_ID, params.getFacilityId());
    predicate = addEqualFilter(predicate, builder, root, PROGRAM_ID, params.getProgramId());
    predicate = addEqualFilter(predicate, builder, root, TARGET_YEAR, params.getTargetYear());
    return addInFilter(predicate, builder, root, STATUS, params.getStatuses());
  }

  // One "programId = ? AND field IN (...)" per program keeps the query short for a user who
  // supervises many facilities in few programs.
  private Predicate inProgramPairs(CriteriaBuilder builder, Root<Forecast> root, String field,
      Set<Pair<UUID, UUID>> programPairs) {
    Map<UUID, Set<UUID>> valuesByProgram = programPairs.stream()
        .collect(groupingBy(Pair::getLeft, mapping(Pair::getRight, toSet())));

    return builder.or(valuesByProgram.entrySet().stream()
        .map(entry -> builder.and(builder.equal(root.get(PROGRAM_ID), entry.getKey()),
            root.get(field).in(entry.getValue())))
        .toArray(Predicate[]::new));
  }

  private Page<Forecast> findPage(
      BiFunction<CriteriaBuilder, Root<Forecast>, Predicate> where, Pageable pageable) {
    CriteriaBuilder builder = getCriteriaBuilder();

    CriteriaQuery<Long> countQuery = builder.createQuery(Long.class);
    Root<Forecast> countRoot = countQuery.from(Forecast.class);
    countQuery.select(builder.count(countRoot)).where(where.apply(builder, countRoot));
    Long count = countEntities(countQuery);

    if (isZeroEntities(count)) {
      return Pagination.getPage(Collections.emptyList(), pageable, count);
    }

    CriteriaQuery<Forecast> query = builder.createQuery(Forecast.class);
    Root<Forecast> root = query.from(Forecast.class);
    List<Order> orders = new ArrayList<>(QueryUtils.toOrders(pageable.getSort(), root, builder));
    if (pageable.getSort().isUnsorted()) {
      orders.add(builder.asc(root.get(CREATED_DATE)));
    }
    // The id ends every ordering, so that LIMIT/OFFSET pages neither repeat nor skip rows.
    if (null == pageable.getSort().getOrderFor(ID)) {
      orders.add(builder.asc(root.get(ID)));
    }
    query.select(root).where(where.apply(builder, root)).orderBy(orders);

    return Pagination.getPage(getEntities(query, pageable), pageable, count);
  }

}
