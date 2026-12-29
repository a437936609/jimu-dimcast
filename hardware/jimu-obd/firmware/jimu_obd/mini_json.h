#pragma once

#include <Arduino.h>
#include <ctype.h>

// Zero-dependency lightweight JSON helper for flat objects & integer/hex arrays.

inline String jsonEscape(const String& s) {
  String out;
  out.reserve(s.length() + 8);
  for (size_t i = 0; i < s.length(); i++) {
    char c = s[i];
    switch (c) {
      case '"':  out += "\\\""; break;
      case '\\': out += "\\\\"; break;
      case '\b': out += "\\b"; break;
      case '\f': out += "\\f"; break;
      case '\n': out += "\\n"; break;
      case '\r': out += "\\r"; break;
      case '\t': out += "\\t"; break;
      default:
        if ((uint8_t)c < 0x20) {
          char buf[8];
          snprintf(buf, sizeof(buf), "\\u%04x", (unsigned)(uint8_t)c);
          out += buf;
        } else {
          out += c;
        }
        break;
    }
  }
  return out;
}

inline int jsonFindValueStart(const String& body, const char* key) {
  String pat = "\"";
  pat += key;
  pat += "\"";
  int pos = 0;
  while (true) {
    int idx = body.indexOf(pat, pos);
    if (idx < 0) return -1;
    int p = idx + pat.length();
    while (p < (int)body.length() && isspace((unsigned char)body[p])) p++;
    if (p < (int)body.length() && body[p] == ':') {
      p++;
      while (p < (int)body.length() && isspace((unsigned char)body[p])) p++;
      return p;
    }
    pos = idx + 1;
  }
}

inline bool jsonGetString(const String& body, const char* key, String& out) {
  int p = jsonFindValueStart(body, key);
  if (p < 0 || p >= (int)body.length() || body[p] != '"') return false;
  p++;
  String res;
  while (p < (int)body.length()) {
    char c = body[p++];
    if (c == '\\' && p < (int)body.length()) {
      char n = body[p++];
      switch (n) {
        case '"':  res += '"'; break;
        case '\\': res += '\\'; break;
        case '/':  res += '/'; break;
        case 'n':  res += '\n'; break;
        case 'r':  res += '\r'; break;
        case 't':  res += '\t'; break;
        case 'u': {
          if (p + 4 <= (int)body.length()) {
            char hx[5] = { body[p], body[p + 1], body[p + 2], body[p + 3], '\0' };
            uint32_t cp = (uint32_t)strtoul(hx, nullptr, 16);
            p += 4;
            if (cp >= 0x20 && cp <= 0x7E) {
              res += (char)cp;
            }
          }
          break;
        }
        default:   res += n; break;
      }
    } else if (c == '"') {
      out = res;
      return true;
    } else {
      res += c;
    }
  }
  return false;
}

inline bool jsonGetInt(const String& body, const char* key, int32_t& out) {
  int p = jsonFindValueStart(body, key);
  if (p < 0 || p >= (int)body.length()) return false;
  if (body[p] == '"') {
    String s;
    if (!jsonGetString(body, key, s)) return false;
    s.trim();
    if (s.startsWith("0x") || s.startsWith("0X")) {
      out = (int32_t)strtol(s.c_str() + 2, nullptr, 16);
    } else {
      out = (int32_t)strtol(s.c_str(), nullptr, 10);
    }
    return true;
  }
  char* endPtr = nullptr;
  long v = strtol(body.c_str() + p, &endPtr, 0);
  if (endPtr == body.c_str() + p) return false;
  out = (int32_t)v;
  return true;
}

inline bool jsonGetBool(const String& body, const char* key, bool& out) {
  int p = jsonFindValueStart(body, key);
  if (p < 0 || p >= (int)body.length()) return false;
  if (body.startsWith("true", p))  { out = true;  return true; }
  if (body.startsWith("false", p)) { out = false; return true; }
  if (body[p] == '1') { out = true; return true; }
  if (body[p] == '0') { out = false; return true; }
  return false;
}

inline bool jsonGetUint32Array(const String& body, const char* key, uint32_t* arr, size_t maxCount, size_t& outCount) {
  int p = jsonFindValueStart(body, key);
  if (p < 0 || p >= (int)body.length() || body[p] != '[') return false;
  p++;
  outCount = 0;
  while (p < (int)body.length()) {
    while (p < (int)body.length() && (isspace((unsigned char)body[p]) || body[p] == ',')) p++;
    if (p >= (int)body.length() || body[p] == ']') return true;
    uint32_t val = 0;
    if (body[p] == '"') {
      p++;
      int start = p;
      while (p < (int)body.length() && body[p] != '"') p++;
      String tok = body.substring(start, p);
      if (p < (int)body.length()) p++;
      tok.trim();
      const char* s = tok.c_str();
      if (tok.startsWith("0x") || tok.startsWith("0X")) s += 2;
      if (*s == '\0') return false;
      char* endPtr = nullptr;
      val = (uint32_t)strtoul(s, &endPtr, 16);
      if (endPtr == s || *endPtr != '\0') return false;
    } else {
      char* endPtr = nullptr;
      val = (uint32_t)strtoul(body.c_str() + p, &endPtr, 0);
      if (endPtr == body.c_str() + p) return false;
      p = (int)(endPtr - body.c_str());
    }
    if (outCount < maxCount) {
      arr[outCount++] = val;
    }
  }
  return false;
}
