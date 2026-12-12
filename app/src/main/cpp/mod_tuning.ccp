/*
 * mod_tuning.cpp — tuning state + the JNI setters the mod panel calls
 *
 * Drop into:  app/src/main/cpp/mod_tuning.cpp
 *
 * The symbol names below are JNI's mangled form of
 *     org.mattvchandler.a2050.ModMenu
 * which is where ModMenu.java lives. If you move that class to a different
 * package you must rename every function here to match, or the panel will
 * silently do nothing (the Java side swallows the UnsatisfiedLinkError).
 */

#include "mod_tuning.h"

#include <jni.h>

namespace mod_tuning {

std::atomic<float> speed  {1.0f};
std::atomic<float> gravity{1.0f};
std::atomic<float> bounce {1.0f};
std::atomic<float> fling  {1.0f};
std::atomic<bool>  freeze {false};

void reset_all() {
    speed  .store(1.0f,  std::memory_order_relaxed);
    gravity.store(1.0f,  std::memory_order_relaxed);
    bounce .store(1.0f,  std::memory_order_relaxed);
    fling  .store(1.0f,  std::memory_order_relaxed);
    freeze .store(false, std::memory_order_relaxed);
}

} // namespace mod_tuning

namespace {

/* Clamp and reject NaN.
 * NaN survives every comparison (NaN < lo is false, NaN > hi is false), so the
 * `v == v` test has to come first — otherwise a NaN sails straight through and
 * turns every ball position it touches into a NaN the physics step can never
 * recover from. */
float sane(float v, float lo, float hi) {
    if (!(v == v)) return lo;
    if (v < lo) return lo;
    if (v > hi) return hi;
    return v;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeSetSpeed(
        JNIEnv* /*env*/, jclass /*clazz*/, jfloat v)
{
    mod_tuning::speed.store(sane(v, 0.0f, 16.0f), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeSetGravity(
        JNIEnv* /*env*/, jclass /*clazz*/, jfloat v)
{
    mod_tuning::gravity.store(sane(v, 0.0f, 32.0f), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeSetBounce(
        JNIEnv* /*env*/, jclass /*clazz*/, jfloat v)
{
    mod_tuning::bounce.store(sane(v, 0.0f, 16.0f), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeSetFling(
        JNIEnv* /*env*/, jclass /*clazz*/, jfloat v)
{
    mod_tuning::fling.store(sane(v, 0.0f, 32.0f), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeSetFreeze(
        JNIEnv* /*env*/, jclass /*clazz*/, jboolean on)
{
    mod_tuning::freeze.store(on == JNI_TRUE, std::memory_order_relaxed);
}

/* Also used by the Java side as a liveness probe: if this returns at all, the
 * library is linked and every other entry point above will work too. */
JNIEXPORT void JNICALL
Java_org_mattvchandler_a2050_ModMenu_nativeReset(
        JNIEnv* /*env*/, jclass /*clazz*/)
{
    mod_tuning::reset_all();
}

} // extern "C"
