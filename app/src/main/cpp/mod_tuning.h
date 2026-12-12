/*
 * mod_tuning.h — shared tuning state for the "2050" mod menu
 *
 * Drop into:  app/src/main/cpp/mod_tuning.h
 *
 * The UI thread writes these; the simulation thread reads them once per frame.
 * They are std::atomic because a torn 32-bit float read on a weakly-ordered
 * core is a real hazard: you can load a half-updated bit pattern, and a NaN
 * in the physics step poisons every position it touches.
 *
 * relaxed ordering is correct here and is the fastest option: nothing else is
 * being published alongside these values, so no acquire/release pairing is
 * needed. The only requirement is that each read sees a complete value.
 *
 * Usage in world.cpp:
 *
 *     if (mod_tuning::frz()) return;
 *     dt *= mod_tuning::spd();
 *     v.y += m_gravity * dt * mod_tuning::grv();
 */

#ifndef MOD_TUNING_H
#define MOD_TUNING_H

#include <atomic>

namespace mod_tuning {

/* 1.0 == the game's own behaviour. Anything else is a multiple of it. */
extern std::atomic<float> speed;    // simulation timestep multiplier
extern std::atomic<float> gravity;  // pull on falling balls, 0 = floaty
extern std::atomic<float> bounce;   // restitution multiplier, >1 adds energy
extern std::atomic<float> fling;    // swipe impulse multiplier
extern std::atomic<bool>  freeze;   // true = the step returns immediately

/* Inline readers: short enough to paste straight into a hot loop. */
inline float spd() { return speed.load(std::memory_order_relaxed); }
inline float grv() { return gravity.load(std::memory_order_relaxed); }
inline float bnc() { return bounce.load(std::memory_order_relaxed); }
inline float flg() { return fling.load(std::memory_order_relaxed); }
inline bool  frz() { return freeze.load(std::memory_order_relaxed); }

/* Restore every value to "normal". Safe to call from any thread, any time. */
void reset_all();

} // namespace mod_tuning

#endif // MOD_TUNING_H
