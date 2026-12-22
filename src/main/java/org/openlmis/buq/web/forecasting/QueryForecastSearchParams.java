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

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.repository.forecasting.ForecastSearchParams;
import org.openlmis.buq.util.Message;
import org.openlmis.buq.web.SearchParams;
import org.springframework.util.MultiValueMap;

/**
 * Reads the query parameters of a forecast search; paging parameters are left to the pageable.
 */
final class QueryForecastSearchParams {

  private static final String FACILITY_ID = "facilityId";
  private static final String PROGRAM_ID = "programId";
  private static final String TARGET_YEAR = "targetYear";
  private static final String STATUS = "status";
  private static final List<String> ALL_PARAMETERS =
      Arrays.asList(FACILITY_ID, PROGRAM_ID, TARGET_YEAR, STATUS);

  private QueryForecastSearchParams() {
  }

  /**
   * Parses the query parameters; an unknown parameter or an unreadable value gives 400.
   */
  static ForecastSearchParams parse(MultiValueMap<String, String> query) {
    SearchParams params = new SearchParams(query);
    params.keySet().stream()
        .filter(key -> !ALL_PARAMETERS.contains(key))
        .findFirst()
        .ifPresent(key -> {
          throw new ValidationMessageException(invalid(key,
              String.join(",", params.get(key))));
        });

    return new ForecastSearchParams(params.getUuid(FACILITY_ID), params.getUuid(PROGRAM_ID),
        parseTargetYear(params), parseStatuses(params));
  }

  private static Integer parseTargetYear(SearchParams params) {
    if (!params.containsKey(TARGET_YEAR)) {
      return null;
    }
    String value = params.getFirst(TARGET_YEAR);
    try {
      return Integer.valueOf(value.trim());
    } catch (NumberFormatException ex) {
      throw new ValidationMessageException(ex, invalid(TARGET_YEAR, value));
    }
  }

  private static Set<ForecastStatus> parseStatuses(SearchParams params) {
    Set<ForecastStatus> statuses = EnumSet.noneOf(ForecastStatus.class);
    if (!params.containsKey(STATUS)) {
      return statuses;
    }
    for (String value : params.get(STATUS)) {
      try {
        statuses.add(ForecastStatus.valueOf(value.trim()));
      } catch (IllegalArgumentException ex) {
        throw new ValidationMessageException(ex, invalid(STATUS, value));
      }
    }
    return statuses;
  }

  private static Message invalid(String parameter, String value) {
    return new Message(MessageKeys.ERROR_FORECAST_SEARCH_PARAMETER_INVALID, parameter, value);
  }

}
