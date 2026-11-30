package cc.huhm.splinklez;

import androidx.activity.ComponentActivity;
import androidx.activity.compose.ComponentActivityKt;
import androidx.compose.runtime.Composer;
import cc.huhm.splinklez.ui.AppRootKt;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;

/**
 * Calls the recovered {@code AppRoot} composable (a top-level function on {@link AppRootKt}).
 * Kotlin source in this module cannot see it: the recovered jar is a separate compilation unit,
 * and AppRoot was internal in the original app.
 */
final class AppRootHost {
    private AppRootHost() {}

    static void setContent(ComponentActivity activity) {
        ComponentActivityKt.setContent(activity, null, new Function2<Composer, Integer, Unit>() {
            @Override
            public Unit invoke(Composer composer, Integer flags) {
                // last int is the default-parameter mask: bit 0 = use the default AppViewModel.
                AppRootKt.AppRoot(null, composer, 0, 1);
                return Unit.INSTANCE;
            }
        });
    }
}
