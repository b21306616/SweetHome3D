/*
 * JsonParser.java
 *
 * Sweet Home 3D, Copyright (c) 2026 Space Mushrooms <info@sweethome3d.com>
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA
 */
package com.sm.sweethome3d.sourceforge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A minimal JSON parser used to read the remote configuration without
 * adding third party libraries. Objects are returned as <code>Map</code>,
 * arrays as <code>List</code>, numbers as <code>Double</code>.
 */
final class JsonParser {
  // Maximum nesting of objects and arrays, to avoid stack overflows with malicious texts
  private static final int MAX_DEPTH = 32;

  private final String text;
  private int          index;
  private int          depth;

  private JsonParser(String text) {
    this.text = text;
  }

  /**
   * Returns the value parsed from the given JSON <code>text</code>.
   * @throws IllegalArgumentException if the text isn't valid JSON
   */
  public static Object parse(String text) {
    JsonParser parser = new JsonParser(text);
    Object value = parser.readValue();
    parser.skipWhitespace();
    if (parser.index != text.length()) {
      throw parser.error("Unexpected trailing characters");
    }
    return value;
  }

  private Object readValue() {
    skipWhitespace();
    if (this.index >= this.text.length()) {
      throw error("Unexpected end of text");
    }
    char c = this.text.charAt(this.index);
    switch (c) {
      case '{' :
        return readObject();
      case '[' :
        return readArray();
      case '"' :
        return readString();
      case 't' :
        return readLiteral("true", Boolean.TRUE);
      case 'f' :
        return readLiteral("false", Boolean.FALSE);
      case 'n' :
        return readLiteral("null", null);
      default :
        return readNumber();
    }
  }

  private Map<String, Object> readObject() {
    Map<String, Object> object = new LinkedHashMap<String, Object>();
    enterContainer();
    skipWhitespace();
    if (peek() == '}') {
      this.index++;
      this.depth--;
      return object;
    }
    while (true) {
      skipWhitespace();
      if (peek() != '"') {
        throw error("Expected a string key");
      }
      String key = readString();
      skipWhitespace();
      expect(':');
      object.put(key, readValue());
      skipWhitespace();
      char c = next();
      if (c == '}') {
        this.depth--;
        return object;
      } else if (c != ',') {
        throw error("Expected ',' or '}'");
      }
    }
  }

  private List<Object> readArray() {
    List<Object> array = new ArrayList<Object>();
    enterContainer();
    skipWhitespace();
    if (peek() == ']') {
      this.index++;
      this.depth--;
      return array;
    }
    while (true) {
      array.add(readValue());
      skipWhitespace();
      char c = next();
      if (c == ']') {
        this.depth--;
        return array;
      } else if (c != ',') {
        throw error("Expected ',' or ']'");
      }
    }
  }

  private String readString() {
    expect('"');
    StringBuilder builder = new StringBuilder();
    while (true) {
      char c = next();
      if (c == '"') {
        return builder.toString();
      } else if (c == '\\') {
        char escaped = next();
        switch (escaped) {
          case '"' :
          case '\\' :
          case '/' :
            builder.append(escaped);
            break;
          case 'b' :
            builder.append('\b');
            break;
          case 'f' :
            builder.append('\f');
            break;
          case 'n' :
            builder.append('\n');
            break;
          case 'r' :
            builder.append('\r');
            break;
          case 't' :
            builder.append('\t');
            break;
          case 'u' :
            if (this.index + 4 > this.text.length()) {
              throw error("Invalid unicode escape");
            }
            try {
              builder.append((char)Integer.parseInt(this.text.substring(this.index, this.index + 4), 16));
            } catch (NumberFormatException ex) {
              throw error("Invalid unicode escape");
            }
            this.index += 4;
            break;
          default :
            throw error("Invalid escape character");
        }
      } else {
        builder.append(c);
      }
    }
  }

  private Object readLiteral(String literal, Object value) {
    if (!this.text.startsWith(literal, this.index)) {
      throw error("Unexpected token");
    }
    this.index += literal.length();
    return value;
  }

  private Double readNumber() {
    int start = this.index;
    while (this.index < this.text.length()
        && "+-0123456789.eE".indexOf(this.text.charAt(this.index)) >= 0) {
      this.index++;
    }
    if (start == this.index) {
      throw error("Unexpected character");
    }
    try {
      return Double.valueOf(this.text.substring(start, this.index));
    } catch (NumberFormatException ex) {
      throw error("Invalid number");
    }
  }

  private void enterContainer() {
    this.index++;
    if (++this.depth > MAX_DEPTH) {
      throw error("Too many nested objects or arrays");
    }
  }

  private void skipWhitespace() {
    while (this.index < this.text.length()
        && Character.isWhitespace(this.text.charAt(this.index))) {
      this.index++;
    }
  }

  private char peek() {
    if (this.index >= this.text.length()) {
      throw error("Unexpected end of text");
    }
    return this.text.charAt(this.index);
  }

  private char next() {
    char c = peek();
    this.index++;
    return c;
  }

  private void expect(char expected) {
    if (next() != expected) {
      throw error("Expected '" + expected + "'");
    }
  }

  private IllegalArgumentException error(String message) {
    return new IllegalArgumentException(message + " at index " + this.index);
  }
}
