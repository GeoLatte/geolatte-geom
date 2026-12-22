package org.geolatte.geom.codec.db.oracle;

import org.junit.rules.ExternalResource;

/** Starts each test with the default SDO point setting and restores the caller's value afterwards. */
public final class SdoPointSettingRule extends ExternalResource {

    private String previousValue;

    @Override
    protected void before() {
        previousValue = System.clearProperty(Settings.USE_SDO_POINT);
    }

    public void set(String value) {
        System.setProperty(Settings.USE_SDO_POINT, value);
    }

    @Override
    protected void after() {
        if (previousValue == null) {
            System.clearProperty(Settings.USE_SDO_POINT);
        } else {
            System.setProperty(Settings.USE_SDO_POINT, previousValue);
        }
    }
}
