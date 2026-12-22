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

package org.openlmis.buq.dto.forecasting;

import static com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.openlmis.buq.domain.forecasting.ForecastRejection;
import org.openlmis.buq.domain.forecasting.ForecastStatus;
import org.openlmis.buq.domain.forecasting.ForecastStatusChange;
import org.openlmis.buq.dto.BaseDto;

/**
 * A status change of a forecast; a change to REJECTED carries its rejection.
 */
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public final class ForecastStatusChangeDto extends BaseDto {

  private ForecastStatus status;
  private UUID authorId;

  @JsonFormat(shape = STRING)
  private ZonedDateTime occurredDate;

  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Rejection rejection;

  /**
   * Creates new instance based on domain object, with its rejection or null.
   */
  static ForecastStatusChangeDto newInstance(ForecastStatusChange statusChange,
      ForecastRejection rejection) {
    ForecastStatusChangeDto dto = new ForecastStatusChangeDto();
    dto.setId(statusChange.getId());
    dto.setStatus(statusChange.getStatus());
    dto.setAuthorId(statusChange.getAuthorId());
    dto.setOccurredDate(statusChange.getOccurredDate());
    if (null != rejection) {
      dto.setRejection(Rejection.newInstance(rejection));
    }
    return dto;
  }

  @Getter
  @Setter
  @NoArgsConstructor
  @EqualsAndHashCode
  @ToString
  public static final class Rejection {
    private List<UUID> rejectionReasonIds;
    private String generalComments;

    static Rejection newInstance(ForecastRejection rejection) {
      Rejection exported = new Rejection();
      exported.setRejectionReasonIds(new ArrayList<>(rejection.getRejectionReasonIds()));
      exported.setGeneralComments(rejection.getGeneralComments());
      return exported;
    }
  }

}
