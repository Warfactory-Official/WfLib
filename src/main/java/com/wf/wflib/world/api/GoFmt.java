package com.wf.wflib.world.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.TreeMap;

/** Go fmt verbs the problem texts use: %g, %.Nf (exact value, half-even), %q, %v of []string, comma. */
public final class GoFmt {

    private GoFmt() {}

    /** %g / %v: shortest digits; strconv shortest => eprec 6: exponent form when exp < -4 || exp >= 6. */
    public static String g(double v) {
        if (Double.isNaN(v)) {
            return "NaN";
        }
        if (Double.isInfinite(v)) {
            return v > 0 ? "+Inf" : "-Inf";
        }
        if (v == 0) {
            return Double.doubleToRawLongBits(v) < 0 ? "-0" : "0";
        }
        BigDecimal d = new BigDecimal(Double.toString(Math.abs(v))).stripTrailingZeros();
        String digits = d.unscaledValue().toString();
        int exp = digits.length() - 1 - d.scale();
        String sign = v < 0 ? "-" : "";
        if (exp < -4 || exp >= 6) {
            String mant = digits.length() > 1 ? digits.charAt(0) + "." + digits.substring(1) : digits;
            String es = String.valueOf(Math.abs(exp));
            return sign + mant + "e" + (exp < 0 ? "-" : "+") + (es.length() < 2 ? "0" + es : es);
        }
        return sign + d.toPlainString();
    }

    /** %.Nf: exact binary value rounded half-even. */
    public static String f(double v, int prec) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return g(v);
        }
        BigDecimal r = new BigDecimal(v).setScale(prec, RoundingMode.HALF_EVEN);
        String s = r.toPlainString();
        return r.signum() == 0 && Double.doubleToRawLongBits(v) < 0 ? "-" + s : s;
    }

    /** %q for printable strings. */
    public static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\t' -> b.append("\\t");
                default -> b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    /** %v of []string. */
    public static String list(List<String> items) {
        return "[" + String.join(" ", items) + "]";
    }

    /** %v of a decoded JSON value. */
    public static String v(JsonElement e) {
        if (e == null || e.isJsonNull()) {
            return "<nil>";
        }
        if (e instanceof JsonPrimitive p) {
            return p.isNumber() ? g(p.getAsDouble()) : p.getAsString();
        }
        if (e instanceof JsonArray a) {
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < a.size(); i++) {
                b.append(i > 0 ? " " : "").append(v(a.get(i)));
            }
            return b.append(']').toString();
        }
        StringBuilder b = new StringBuilder("map[");
        boolean first = true;
        for (var en : new TreeMap<>(((JsonObject) e).asMap()).entrySet()) {
            b.append(first ? "" : " ").append(en.getKey()).append(':').append(v(en.getValue()));
            first = false;
        }
        return b.append(']').toString();
    }

    /** Python {:,.0f}. */
    public static String comma(double v) {
        String s = f(v, 0);
        boolean neg = s.startsWith("-");
        if (neg) {
            s = s.substring(1);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) {
                out.append(',');
            }
            out.append(s.charAt(i));
        }
        return neg ? "-" + out : out.toString();
    }

    /** Go fmt.Sprint of a JSON value: strings bare, null "<nil>". */
    public static String sprint(@Nullable JsonElement v) {
        if (v == null || v instanceof JsonNull) {
            return "<nil>";
        }
        if (v instanceof JsonPrimitive p) {
            return p.isString() ? p.getAsString() : p.isNumber() ? g(p.getAsDouble()) : p.toString();
        }
        return v.toString();
    }
}
