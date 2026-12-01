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

import java.util.Optional;
import java.util.UUID;
import javax.persistence.LockModeType;
import org.javers.spring.annotation.JaversSpringDataAuditable;
import org.openlmis.buq.domain.forecasting.Forecast;
import org.openlmis.buq.repository.BaseAuditableRepository;
import org.openlmis.buq.repository.forecasting.custom.ForecastRepositoryCustom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.data.repository.query.Param;

@JaversSpringDataAuditable
public interface ForecastRepository extends
    PagingAndSortingRepository<Forecast, UUID>,
    BaseAuditableRepository<Forecast, UUID>, ForecastRepositoryCustom {

  /**
   * Finds the forecast and locks its row until the transaction ends, so two prepares of one
   * draft run one after the other instead of deleting each other's line items.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Forecast> findByFacilityIdAndProgramIdAndTargetYear(UUID facilityId, UUID programId,
      Integer targetYear);

  /**
   * Finds the forecast and locks its row until the transaction ends, so that two status changes
   * of one forecast run one after the other. Load the forecast through this finder before any
   * other read in the transaction: a later query returns the already loaded instance unchanged.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT f FROM Forecast f WHERE f.id = :id")
  Optional<Forecast> findLockedById(@Param("id") UUID id);

  @Query(value = "SELECT\n"
      + "    f.*\n"
      + "FROM\n"
      + "    buq.forecasts f\n"
      + "WHERE\n"
      + "    id NOT IN (\n"
      + "        SELECT\n"
      + "            id\n"
      + "        FROM\n"
      + "            buq.forecasts f\n"
      + "            INNER JOIN buq.jv_global_id g "
      + "ON CAST(f.id AS varchar) = SUBSTRING(g.local_id, 2, 36)\n"
      + "            INNER JOIN buq.jv_snapshot s  ON g.global_id_pk = s.global_id_fk\n"
      + "    )\n",
      nativeQuery = true)
  Page<Forecast> findAllWithoutSnapshots(Pageable pageable);

}
