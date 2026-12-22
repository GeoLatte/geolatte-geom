import org.geolatte.geom.codec.db.oracle.Settings;
import org.geolatte.geom.codec.db.oracle.SdoPointSettingRule;
import org.junit.Rule;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Created by Karel Maesen, Geovise BVBA on 04/12/16.
 */
public class TestSettings {

    @Rule
    public final SdoPointSettingRule sdoPointSetting = new SdoPointSettingRule();

    @Test
    public void disabledByDefault() {
        assertFalse(Settings.useSdoPointType());
    }

    @Test
    public void enabledByTrue() {
        sdoPointSetting.set("true");
        assertTrue(Settings.useSdoPointType());
    }

    @Test
    public void enabledByOne() {
        sdoPointSetting.set("1");
        assertTrue(Settings.useSdoPointType());
    }

    @Test
    public void disabledByFalse() {
        sdoPointSetting.set("false");
        assertFalse(Settings.useSdoPointType());
    }

    @Test
    public void disabledByZero() {
        sdoPointSetting.set("0");
        assertFalse(Settings.useSdoPointType());
    }
}
