package nl.smartphonemod.client;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;

/** Knows whether a shader pack (Iris / Oculus) is on, so things that shaders draw wrong can take a safer path. */
public final class ShaderCompat {
    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static Object api;
    private static Method inUse;
    private static boolean failed;

    private ShaderCompat() {
    }

    public static boolean shadersOn() {
        if (!IRIS || failed) return false;
        try {
            if (inUse == null) {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = c.getMethod("getInstance").invoke(null);
                inUse = c.getMethod("isShaderPackInUse");
            }
            return (boolean) inUse.invoke(api);
        } catch (Throwable t) {
            failed = true;
            return false;
        }
    }
}
