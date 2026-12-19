package com.raulshma.jellyplay.core.ui.animation

import kotlin.test.assertEquals
import kotlin.test.Test

class NavTransitionPolicyTest {

    private val policy = DefaultNavTransitionPolicy

    private fun ctx(
        target: NavRouteClass,
        initial: NavRouteClass,
        direction: NavDirection = NavDirection.FORWARD,
        reduced: Boolean = false,
        supportsPredictivePop: Boolean = true,
    ) = NavTransitionContext(target, initial, direction, reduced, supportsPredictivePop)

    // ---- Reduce-motion contract: everything flattens to INSTANT ----

    @Test
    fun reducedMotion_alwaysInstant_regardlessOfRoute() {
        NavRouteClass.values().forEach { target ->
            NavRouteClass.values().forEach { initial ->
                NavDirection.values().forEach { dir ->
                    val kind = policy.kind(ctx(target, initial, dir, reduced = true))
                    assertEquals(NavTransitionKind.INSTANT, kind, "Reduced motion should be INSTANT for $target/$initial/$dir")
                }
            }
        }
    }

    // ---- Ambient & fullscreen always fade ----

    @Test
    fun ambientTarget_fades() {
        assertEquals(
            NavTransitionKind.FADE,
            policy.kind(ctx(NavRouteClass.AMBIENT, NavRouteClass.DEFAULT)),
        )
    }

    @Test
    fun ambientInitial_fades() {
        assertEquals(
            NavTransitionKind.FADE,
            policy.kind(ctx(NavRouteClass.DEFAULT, NavRouteClass.AMBIENT)),
        )
    }

    @Test
    fun fullscreenTarget_fades() {
        assertEquals(
            NavTransitionKind.FADE,
            policy.kind(ctx(NavRouteClass.FULLSCREEN, NavRouteClass.DEFAULT)),
        )
    }

    // ---- Forward direction ----

    @Test
    fun forward_modalTarget_isModalPush() {
        assertEquals(
            NavTransitionKind.MODAL_PUSH,
            policy.kind(ctx(NavRouteClass.MODAL, NavRouteClass.DEFAULT)),
        )
    }

    @Test
    fun forward_modalTarget_overDetail_isModalPush() {
        // e.g. opening the Requests modal from a PersonDetail screen: the modal
        // target wins over the detail initial route. Modal membership now
        // comes from per-route member metadata, so this pins the bucket
        // interplay the old predicate lists used to own.
        assertEquals(
            NavTransitionKind.MODAL_PUSH,
            policy.kind(ctx(NavRouteClass.MODAL, NavRouteClass.DETAIL)),
        )
    }

    @Test
    fun forward_settingsModal_to_settingsModal_isModalPush() {
        // e.g. Integrations → ArrSettings (a modal opening another modal).
        assertEquals(
            NavTransitionKind.MODAL_PUSH,
            policy.kind(ctx(NavRouteClass.MODAL, NavRouteClass.MODAL)),
        )
    }

    @Test
    fun forward_tabToTab_isFadeThrough() {
        assertEquals(
            NavTransitionKind.FADE_THROUGH,
            policy.kind(ctx(NavRouteClass.TOP_LEVEL_TAB, NavRouteClass.TOP_LEVEL_TAB)),
        )
    }

    @Test
    fun forward_detailTarget_isSharedAxisPush() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_PUSH,
            policy.kind(ctx(NavRouteClass.DETAIL, NavRouteClass.DEFAULT)),
        )
    }

    @Test
    fun forward_default_isSharedAxisPush() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_PUSH,
            policy.kind(ctx(NavRouteClass.DEFAULT, NavRouteClass.DEFAULT)),
        )
    }

    // ---- Pop direction ----

    @Test
    fun pop_fromModal_isModalPop() {
        assertEquals(
            NavTransitionKind.MODAL_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.MODAL, NavDirection.POP),
            ),
        )
    }

    @Test
    fun pop_fromDetail_isSharedAxisPop() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.DETAIL, NavDirection.POP),
            ),
        )
    }

    @Test
    fun pop_default_isSharedAxisPop() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.DEFAULT, NavDirection.POP),
            ),
        )
    }

    // ---- Predictive pop ----

    @Test
    fun predictivePop_fromDetail_isSharedAxisPop() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.DETAIL, NavDirection.PREDICTIVE_POP),
            ),
        )
    }

    @Test
    fun predictivePop_default_isSharedAxisPop() {
        assertEquals(
            NavTransitionKind.SHARED_AXIS_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.DEFAULT, NavDirection.PREDICTIVE_POP),
            ),
        )
    }

    // ---- Canonical vocabulary (ADR-0025 decision 4) ----

    @Test
    fun forward_detailAndDefault_shareOneAxis() {
        // The bespoke per-class fractions are retired: detail is no
        // longer a distinct transition from the default push.
        assertEquals(
            policy.kind(ctx(NavRouteClass.DEFAULT, NavRouteClass.DEFAULT)),
            policy.kind(ctx(NavRouteClass.DETAIL, NavRouteClass.DEFAULT)),
        )
    }

    @Test
    fun predictivePop_fromModal_isModalPop() {
        assertEquals(
            NavTransitionKind.MODAL_POP,
            policy.kind(
                ctx(NavRouteClass.DEFAULT, NavRouteClass.MODAL, NavDirection.PREDICTIVE_POP),
            ),
        )
    }

    @Test
    fun predictivePop_tabToTab_isPlainFade() {
        // Decision 5: tabs do not scrub — the predictive transform for a
        // tab switch is a plain fade, not the fade-through scale (which
        // stays the non-gesture pop treatment, pinned below).
        assertEquals(
            NavTransitionKind.FADE,
            policy.kind(
                ctx(
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavDirection.PREDICTIVE_POP,
                ),
            ),
        )
    }

    @Test
    fun pop_tabToTab_isFadeThrough() {
        assertEquals(
            NavTransitionKind.FADE_THROUGH,
            policy.kind(
                ctx(
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavDirection.POP,
                ),
            ),
        )
    }

    @Test
    fun predictivePop_withoutPredictiveSupport_usesCommittedPop_fromDetail() {
        // ADR-0025 decisions 15–16: TV and desktop have no predictive pop
        // (remote back / Esc / Alt+Left commit), so a predictive request
        // resolves as the ordinary pop transform.
        assertEquals(
            NavTransitionKind.SHARED_AXIS_POP,
            policy.kind(
                ctx(
                    NavRouteClass.DEFAULT,
                    NavRouteClass.DETAIL,
                    NavDirection.PREDICTIVE_POP,
                    supportsPredictivePop = false,
                ),
            ),
        )
    }

    @Test
    fun predictivePop_withoutPredictiveSupport_tabToTab_usesCommittedPop() {
        assertEquals(
            NavTransitionKind.FADE_THROUGH,
            policy.kind(
                ctx(
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavRouteClass.TOP_LEVEL_TAB,
                    NavDirection.PREDICTIVE_POP,
                    supportsPredictivePop = false,
                ),
            ),
        )
    }
}
