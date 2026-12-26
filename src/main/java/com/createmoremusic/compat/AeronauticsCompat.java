package com.createmoremusic.compat;

import com.createmoremusic.CreateMoreMusic;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Soft-compatibility bridge for Create: Aeronautics (Sable 2.x sub-levels).
 * Guards all Sable API access behind ModList.get().isLoaded("sable") and cached reflection.
 */
public final class AeronauticsCompat {

    private static final String SABLE_MOD_ID = "sable";

    private static boolean initialized = false;
    private static boolean available = false;
    private static Object sableHelper = null;
    private static Method getContainingClientMethod = null;
    private static Method renderPoseMethod = null;
    private static Method logicalPoseMethod = null;
    private static Method transformPositionPose3dcMethod = null;
    private static Method transformPositionPose3dMethod = null;
    private static Method projectOutOfSubLevelMethod = null;

    private AeronauticsCompat() {
    }

    public static boolean isSableLoaded() {
        return ModList.get().isLoaded(SABLE_MOD_ID);
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!isSableLoaded()) {
            return;
        }
        try {
            Class<?> sableClass = Class.forName("dev.ryanhcode.sable.Sable");
            Field helperField = sableClass.getField("HELPER");
            sableHelper = helperField.get(null);
            if (sableHelper == null) {
                return;
            }
            Class<?> helperClass = sableHelper.getClass();
            try {
                getContainingClientMethod = helperClass.getMethod("getContainingClient", Vector3dc.class);
            } catch (NoSuchMethodException ignored) {
            }
            try {
                projectOutOfSubLevelMethod = helperClass.getMethod("projectOutOfSubLevel", Level.class, Vector3d.class);
            } catch (NoSuchMethodException ignored) {
            }
            Class<?> clientSubLevelClass = Class.forName("dev.ryanhcode.sable.sublevel.ClientSubLevel");
            try {
                renderPoseMethod = clientSubLevelClass.getMethod("renderPose");
            } catch (NoSuchMethodException ignored) {
            }
            try {
                logicalPoseMethod = clientSubLevelClass.getMethod("logicalPose");
            } catch (NoSuchMethodException ignored) {
            }
            try {
                Class<?> pose3dc = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
                transformPositionPose3dcMethod = pose3dc.getMethod("transformPosition", Vector3d.class);
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            }
            try {
                Class<?> pose3d = Class.forName("dev.ryanhcode.sable.companion.math.Pose3d");
                transformPositionPose3dMethod = pose3d.getMethod("transformPosition", Vector3d.class);
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            }
            available = (projectOutOfSubLevelMethod != null) || (getContainingClientMethod != null);
            CreateMoreMusic.LOGGER.info("Create: Aeronautics (Sable) soft-compat initialized (available={}).", available);
        } catch (Throwable t) {
            CreateMoreMusic.LOGGER.warn("Failed to initialize Sable soft-compat; falling back to static coordinates.", t);
            available = false;
        }
    }

    public static Vec3 resolveClientWorldPos(Level level, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (!isSableLoaded()) {
            return center;
        }
        ensureInitialized();
        if (!available || sableHelper == null) {
            return center;
        }
        Vector3d vec = new Vector3d(center.x, center.y, center.z);
        try {
            if (getContainingClientMethod != null) {
                Object subLevel = getContainingClientMethod.invoke(sableHelper, vec);
                if (subLevel != null) {
                    if (renderPoseMethod != null && transformPositionPose3dcMethod != null) {
                        Object pose = renderPoseMethod.invoke(subLevel);
                        if (pose != null) {
                            transformPositionPose3dcMethod.invoke(pose, vec);
                            return new Vec3(vec.x, vec.y, vec.z);
                        }
                    }
                    if (logicalPoseMethod != null && transformPositionPose3dMethod != null) {
                        Object pose = logicalPoseMethod.invoke(subLevel);
                        if (pose != null) {
                            transformPositionPose3dMethod.invoke(pose, vec);
                            return new Vec3(vec.x, vec.y, vec.z);
                        }
                    }
                }
            }
            if (projectOutOfSubLevelMethod != null && level != null) {
                Object out = projectOutOfSubLevelMethod.invoke(sableHelper, level, vec);
                if (out instanceof Vector3d v) {
                    return new Vec3(v.x, v.y, v.z);
                }
            }
        } catch (Throwable ignored) {
        }
        return center;
    }

    public static Vec3 resolveServerWorldPos(Level level, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (!isSableLoaded() || level == null) {
            return center;
        }
        ensureInitialized();
        if (!available || sableHelper == null || projectOutOfSubLevelMethod == null) {
            return center;
        }
        try {
            Vector3d vec = new Vector3d(center.x, center.y, center.z);
            Object out = projectOutOfSubLevelMethod.invoke(sableHelper, level, vec);
            if (out instanceof Vector3d v) {
                return new Vec3(v.x, v.y, v.z);
            }
        } catch (Throwable ignored) {
        }
        return center;
    }
}
