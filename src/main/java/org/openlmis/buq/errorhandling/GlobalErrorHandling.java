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

package org.openlmis.buq.errorhandling;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.openlmis.buq.exception.AuthenticationMessageException;
import org.openlmis.buq.exception.ContentNotFoundMessageException;
import org.openlmis.buq.exception.NotFoundException;
import org.openlmis.buq.exception.PermissionMessageException;
import org.openlmis.buq.exception.ValidationMessageException;
import org.openlmis.buq.i18n.MessageKeys;
import org.openlmis.buq.service.DataRetrievalException;
import org.openlmis.buq.util.Message;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Global error handling for all controllers in the service.
 * Contains common error handling mappings.
 */
@ControllerAdvice
public class GlobalErrorHandling extends AbstractErrorHandling {

  private static final Map<String, String> CONSTRAINT_MAP = new HashMap<>();

  static {
    CONSTRAINT_MAP.put("unq_source_of_fund_name", MessageKeys.ERROR_SOURCE_OF_FUND_NAME_DUPLICATED);
    CONSTRAINT_MAP.put("remarks_unique_name", MessageKeys.ERROR_REMARK_NAME_DUPLICATED);
    CONSTRAINT_MAP.put("population_segments_code_unique",
        MessageKeys.ERROR_POPULATION_SEGMENT_CODE_DUPLICATED);
    CONSTRAINT_MAP.put("fkey_population_segments", MessageKeys.ERROR_POPULATION_SEGMENT_IN_USE);
    CONSTRAINT_MAP.put("supply_ratios_vaccine_supply_unique",
        MessageKeys.ERROR_SUPPLY_RATIO_DUPLICATED);
    CONSTRAINT_MAP.put("supply_ratios_distinct_orderables_check",
        MessageKeys.ERROR_SUPPLY_RATIO_SAME_ORDERABLE);
    CONSTRAINT_MAP.put("forecasting_settings_program_orderable_unique",
        MessageKeys.ERROR_FORECASTING_SETTING_DUPLICATED);
    CONSTRAINT_MAP.put("forecasts_facility_program_year_unique",
        MessageKeys.ERROR_FORECAST_DUPLICATED);
  }

  @ExceptionHandler(NotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  @ResponseBody
  public Message.LocalizedMessage handleNotFoundException(NotFoundException ex) {
    return getLocalizedMessage(ex);
  }

  /**
   * Handles Message exceptions and returns status 400 Bad Request.
   *
   * @param ex the ValidationMessageException to handle
   * @return the error response for the user
   */
  @ExceptionHandler(ValidationMessageException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ResponseBody
  public Message.LocalizedMessage handleMessageException(ValidationMessageException ex) {
    return getLocalizedMessage(ex);
  }

  /**
   * Handles data integrity violation exception.
   * @param ex the data integrity exception
   * @return the user-oriented error message.
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ResponseBody
  public Message.LocalizedMessage handleDataIntegrityViolation(DataIntegrityViolationException ex) {
    if (ex.getCause() instanceof ConstraintViolationException) {
      ConstraintViolationException cause = (ConstraintViolationException) ex.getCause();
      String messageKey = CONSTRAINT_MAP.get(cause.getConstraintName());
      if (messageKey != null) {
        return getLocalizedMessage(new Message(messageKey));
      }
    }

    return getLocalizedMessage(new Message(ex.getMessage()));
  }

  @ExceptionHandler(AuthenticationMessageException.class)
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  @ResponseBody
  public Message.LocalizedMessage handleAuthenticationException(AuthenticationMessageException ex) {
    return getLocalizedMessage(ex);
  }

  /**
   * Handles Message exceptions and returns status 500.
   *
   * @param ex the DataRetrievalException to handle
   * @return the error response for the user
   */
  @ExceptionHandler(DataRetrievalException.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  @ResponseBody
  public Message.LocalizedMessage handleDataRetrievalException(DataRetrievalException ex) {
    return getLocalizedMessage(ex);
  }

  @ExceptionHandler(ContentNotFoundMessageException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  @ResponseBody
  public Message.LocalizedMessage handleContentNotFoundMessageException(
      ContentNotFoundMessageException ex) {
    return getLocalizedMessage(ex);
  }

  /**
   * Handles validation exceptions. Names one invalid field: the first by name when several are
   * invalid, and its first constraint by code when it breaks several, since the validator reports
   * them in no fixed order.
   * @param ex the validation exception.
   * @return the user-oriented error message.
   */
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseBody
  public Message.LocalizedMessage handleValidationExceptions(
          MethodArgumentNotValidException ex) {
    BindingResult bindingResult = ex.getBindingResult();
    Optional<FieldError> fieldError = bindingResult.getFieldErrors().stream()
        .min(Comparator.comparing(FieldError::getField)
            .thenComparing(FieldError::getCode, Comparator.nullsFirst(Comparator.naturalOrder())));
    if (fieldError.isPresent()) {
      return getLocalizedMessage(new Message(MessageKeys.ERROR_VALIDATION_FIELD_INVALID,
          fieldError.get().getField(), fieldError.get().getDefaultMessage()));
    }

    ObjectError globalError = bindingResult.getGlobalError();
    return getLocalizedMessage(new Message(MessageKeys.ERROR_VALIDATION_FIELD_INVALID,
        bindingResult.getObjectName(),
        null == globalError ? null : globalError.getDefaultMessage()));
  }

  /**
   * Handles request bodies Jackson cannot map, such as an unknown enum constant or a malformed
   * UUID. These fail before bean validation runs.
   */
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ExceptionHandler(HttpMessageNotReadableException.class)
  @ResponseBody
  public Message.LocalizedMessage handleMessageNotReadable(HttpMessageNotReadableException ex) {
    Throwable cause = ex.getMostSpecificCause();
    String detail = cause instanceof JsonProcessingException
        ? ((JsonProcessingException) cause).getOriginalMessage()
        : cause.getMessage();
    return getLocalizedMessage(new Message(MessageKeys.ERROR_REQUEST_BODY_UNREADABLE, detail));
  }

  @ExceptionHandler(PermissionMessageException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  @ResponseBody
  public Message.LocalizedMessage handlePermissionException(PermissionMessageException ex) {
    return getLocalizedMessage(ex);
  }
}
