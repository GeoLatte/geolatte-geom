package org.geolatte.geom;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.lang.String.format;

/**
 * Converts geographic coordinates between decimal degrees and degrees, minutes and seconds (DMS).
 * Longitudes must be in [-180, 360] and values above 180 are normalized by subtracting 360.
 * Latitudes must be in [-90, 90]. Negative zero denotes west or south.
 *
 * <p>DMS input uses unsigned degrees and minutes, decimal seconds and an uppercase hemisphere.
 * The degree symbol is optional when whitespace separates degrees from minutes.
 * Minutes and seconds must each be less than 60. Surrounding whitespace is allowed.
 * Malformed or out-of-range coordinates cause an {@link IllegalArgumentException}.
 * A null input string causes a {@link NullPointerException}.</p>
 */
public class DecimalDegree {

    private static final String DMS_FIELDS =
            "\\s*(\\d++)(?:\\s*°\\s*|\\s+)(\\d++)'\\s*(\\d++(?:\\.\\d*)?|\\.\\d+)''\\s*";
    private static final Pattern DMS_LON = Pattern.compile(DMS_FIELDS + "([EW])\\s*");
    private static final Pattern DMS_LAT = Pattern.compile(DMS_FIELDS + "([NS])\\s*");
    private static final double ARCSECOND_IN_RADIANS = Math.PI / (180 * 3600);

    /** Formats longitude and latitude to the nearest hundredth of an arcsecond. */
    public static String DMS(double lon, double lat) {
        if (!(lon >= -180 && lon <= 360 && lat >= -90 && lat <= 90)) {
            throw new IllegalArgumentException("Expected longitude in [-180, 360] and latitude in [-90, 90]");
        }
        double longitude = lon > 180 ? lon - 360 : lon;
        return toDMS(longitude) + (Math.copySign(1, longitude) < 0 ? "W " : "E ")
                + toDMS(lat) + (Math.copySign(1, lat) < 0 ? "S" : "N");
    }

    public static double secondsToRadians(double v) {
        return v * ARCSECOND_IN_RADIANS;
    }

    /** Parses a DMS longitude followed by a DMS latitude. */
    public static G2D parseDMS(String dms) {
        Matcher longitude = DMS_LON.matcher(dms);
        if (!longitude.lookingAt()) {
            throw new IllegalArgumentException("Expected a DMS longitude followed by a latitude");
        }
        Matcher latitude = DMS_LAT.matcher(dms).region(longitude.end(), dms.length());
        return new G2D(fromDMS(longitude), parseAngle(latitude));
    }

    public static double parseDMSLat(String dms) {
        return parseAngle(DMS_LAT.matcher(dms));
    }

    public static double parseDMSLon(String dms) {
        return parseAngle(DMS_LON.matcher(dms));
    }

    private static double parseAngle(Matcher matcher) {
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid DMS coordinate");
        }
        return fromDMS(matcher);
    }

    private static double fromDMS(Matcher matcher) {
        int degrees = Integer.parseInt(matcher.group(1));
        int minutes = Integer.parseInt(matcher.group(2));
        BigDecimal seconds = new BigDecimal(matcher.group(3));
        char hemisphere = matcher.group(4).charAt(0);
        int limit = switch (hemisphere) {
            case 'E' -> 360;
            case 'W' -> 180;
            default -> 90;
        };
        if (minutes >= 60 || seconds.compareTo(BigDecimal.valueOf(60)) >= 0
                || degrees > limit || (degrees == limit && (minutes != 0 || seconds.signum() != 0))) {
            throw new IllegalArgumentException("DMS coordinate outside its allowed range");
        }

        // Normalize before converting to double so fractions near 180° and 360° keep their hemisphere.
        BigDecimal arcseconds = BigDecimal.valueOf(degrees * 3600 + minutes * 60).add(seconds);
        if (hemisphere == 'E' && arcseconds.compareTo(BigDecimal.valueOf(180 * 3600)) > 0) {
            arcseconds = arcseconds.subtract(BigDecimal.valueOf(360 * 3600));
        }
        double angle = arcseconds.doubleValue() / 3600;
        return hemisphere == 'W' || hemisphere == 'S' ? -angle : angle;
    }

    private static String toDMS(double angle) {
        long hundredthsOfArcsecond = Math.round(Math.abs(angle) * 360_000);
        long degrees = hundredthsOfArcsecond / 360_000;
        long minutes = hundredthsOfArcsecond / 6_000 % 60;
        double seconds = hundredthsOfArcsecond % 6_000 / 100.0;
        return format(Locale.ROOT, "%d° %d' %.2f''", degrees, minutes, seconds);
    }
}
