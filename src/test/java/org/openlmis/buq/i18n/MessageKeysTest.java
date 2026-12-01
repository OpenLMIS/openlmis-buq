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

package org.openlmis.buq.i18n;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.junit.Before;
import org.junit.Test;

public class MessageKeysTest {

  private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)[,}]");

  private Properties messages;

  @Before
  public void setUp() throws IOException {
    messages = new Properties();
    try (InputStream stream = getClass().getClassLoader()
        .getResourceAsStream("messages_en.properties")) {
      assertNotNull("messages_en.properties is not on the classpath", stream);
      messages.load(stream);
    }
  }

  @Test
  public void everyMessageKeyShouldHaveEnglishText() throws IllegalAccessException {
    List<String> missing = new ArrayList<>();
    for (Field field : MessageKeys.class.getDeclaredFields()) {
      if (!isPublicConstant(field) || !String.class.equals(field.getType())) {
        continue;
      }
      String key = (String) field.get(null);
      if (StringUtils.isBlank(messages.getProperty(key))) {
        missing.add(field.getName() + " (" + key + ")");
      }
    }
    assertTrue("messages_en.properties has no text for: " + missing, missing.isEmpty());
  }

  @Test
  public void messagePlaceholdersShouldBeNumberedFromZero() {
    List<String> gaps = new ArrayList<>();
    for (String key : messages.stringPropertyNames()) {
      TreeSet<Integer> indexes = new TreeSet<>();
      Matcher matcher = PLACEHOLDER.matcher(messages.getProperty(key));
      while (matcher.find()) {
        indexes.add(Integer.valueOf(matcher.group(1)));
      }
      if (!indexes.isEmpty() && indexes.last() != indexes.size() - 1) {
        gaps.add(key + " " + indexes);
      }
    }
    assertTrue("placeholders not numbered 0..n in: " + gaps, gaps.isEmpty());
  }

  private boolean isPublicConstant(Field field) {
    int modifiers = field.getModifiers();
    return Modifier.isPublic(modifiers)
        && Modifier.isStatic(modifiers)
        && Modifier.isFinal(modifiers);
  }
}
