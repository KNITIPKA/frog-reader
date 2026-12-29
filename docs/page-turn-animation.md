# Paper page turn

In the reader settings, choose **Pages → Page curl**. The saved `PAGE_CURL`
identifier now selects the paper renderer. Existing animation preferences keep
their values; Slide remains available and Cascade still uses the slide renderer.

The sheet bends over a cylinder in 3D, with perspective, a finger-controlled
diagonal fold, a shaded reverse face and a cast shadow. Swipes control the fold
continuously and can be cancelled. Edge taps, volume keys and selection's edge
auto-advance use the same renderer. RTL publications mirror the physical fold
independently of the app language. The completion screen remains a pager page.

The exact initial touch height selects the grabbed edge point and the centre
of perspective, including touches inside the text. There are no top/middle/bottom
zones snapping a text-height gesture to a page corner. Both pointer coordinates
drive the grabbed point, with the perspective projection accounted for. A
two-dimensional drag owns one page pair and one direction until release and
settling finish. It can start with a vertical corner pull, then reverse or
leave the viewport without navigating across other pages. Pager's horizontal
pointer scrolling is disabled only for Page curl; taps, selection, brightness,
pinch, accessibility actions and programmatic navigation retain their handlers.

The free edge may be far from the finger when the page is taken in the middle.
It catches up at no more than 2.5 times the finger's speed and then stays under
the finger. The roll gets most of its size early, and a short pull only lifts the
edge, so the first centimetre looks like paper rather than a sharp crease. A page
coming back keeps its visible ridge, not its hidden edge, under the finger.
The part folded over casts a soft shadow on its own page. It grows with the height
of the fold, so a barely lifted edge has none.

What the finger does last decides the turn (`PageCurlGesture.releaseTarget`):

- a flick of at least half a page width per second turns the page, or throws it
  back, from any place; a mostly vertical flick only plays with the corner;
- a sheet let go at rest turns once it has been pulled over a third of the width;
- a finger that first trembles the wrong way may still choose the other page
  while the sheet has hardly moved; after a real pull the pair is fixed until UP;
- at either end of the book a pull towards the missing page does nothing, and the
  same finger can still turn to the other side;
- a second finger returns the page, as for a pinch, unless the sheet has already
  been pulled 15% of the width: then it is the other thumb during quick turning.

The sheet starts from the point where the movement was recognised, so it does not
jump by the touch slop.

After release, the last grip interpolates directly to completion or cancellation
without adding a second tap trajectory. The complete bound edge remains fixed:
left for LTR books, right for RTL books. An unreachable diagonal grip meets
that physical constraint: project the grip into its reachable circle and limit
the bend radius before solving the crease. Moving a corner upward continues
upward at this limit rather than translating the whole crease back down. Backwards
turns unroll the previous sheet from the same spine. Each sheet includes its own
page/chapter footer in the cached texture, including the reverse face; the
adjacent page retains its own number rather than sharing a stationary overlay.

At the reach limit, reserve room for a thin cylinder so tiny pointer motion
cannot toggle a visible fold between zero and nonzero radius. The reverse flat
face uses the same ink and shade at every radius, and a sharp visible fold keeps
its contact shadow. During settling to the flat sheet, also straighten the
crease continuously. An interior-height grab otherwise leaves a finite corner
beyond its diagonal crease until the renderer's endpoint reset.

Unhurried taps and volume-key turns take 340 ms with a quintic curve that starts and ends
at zero velocity and acceleration. Settling after UP uses a separate continuation:
project the speed the grip had under the finger onto its straight settling path,
retain velocity towards the selected endpoint, and brake to rest without
overshooting. A stopped finger or reversal starts gently. Distance and release
speed select a 100–340 ms duration; tiny already-flat corrections finish directly.
The initial slope is bounded so even extreme flicks cannot reverse the animation
or start another sheet. Compose still supplies frame timing and animator scale.

A fresh DOWN can interrupt settling immediately. Finish the previous gesture's
already chosen UP target, invalidate its ownership and cancel its job before
accepting the next finger. The old coroutine can neither turn another page nor
clear the new grip. For a tap-driven Pager animation, complete its selected
`targetPage` and cancel its scroll through `requestScrollToPage` before starting
the new tap/swipe. Never consume an entire new gesture just because an animation
is still running. A currently held finger still owns one pair until its UP.

For an interior-height grab, engage diagonal tilt gradually over the first 0.08
of physical sheet progress. This removes the finite triangular fold that otherwise
appears immediately when a vertical movement crosses touch slop. The exact DOWN
height remains the anchor, and established drags follow the pointer without a
temporal filter. The thickness reserved at the spine limit also grows smoothly
rather than introducing a sharp change as the cylinder reaches its contact radius.

Quick tapping has no room for that. `ReaderTurnPace` measures the time between turns
asked for by taps and volume keys: under 500 ms the turn is shortened to fit before the
next touch and sets off at once (`PageCurlMotion.hurriedSpec`), and after two gaps in a
row under 200 ms the pages change without any animation until a gap reaches 300 ms. A
sheet still in the air is finished first, so only one turns at a time. Slide and Stack
follow the same rule.

## Rendering and resource bounds

- Keep the existing Compose `PagerState` as the navigation owner. A finger drag
  leaves Pager at its origin, paints the neighbouring pair in place and updates
  Pager once at the final commit/cancel frame, or at the next DOWN if settling
  is interrupted. Persisted progress and
  completion still come from `settledPage`. Live progress follows the gesture,
  and chapter feedback uses the target chosen at release.
- Record page content into a managed `GraphicsLayer`. An inner graphics layer
  isolates content recording from the outer animation's draw invalidations.
  Text measurement, composable layout and page recording do not run just
  because the fold advances.
- Cache the page texture with `CompositingStrategy.Offscreen`. There is no CPU
  bitmap capture, GPU readback, per-frame texture upload or separate GL surface.
  Pager's existing one-page neighbour window bounds layer ownership; disposal
  releases each managed layer when its page leaves composition.
- Divide only the cylindrical bend into 40 strips. Each flat section takes a
  single projective map, giving at most 42 strips, with offscreen strips culled.
  Tilt the cylinder's coordinates rather than subdividing a full 2D mesh.
- Reuse geometry arrays, matrices, paths, paints and the shadow gradients.
  Cache the strip normals, reuse curvature/perspective for both corners of each
  strip edge, and stop radius solving as soon as its bound stops changing.
  Neighbouring strips overlap by one screen pixel. The reverse face is opaque paper,
  already in its shade, under a faint copy of the page (`reverseLayer`): a page or a
  shade laid separately shines through between strips as thin lines. Clip in screen
  coordinates and light each strip with one plain colour: perspective clips and a
  gradient over every strip made one frame in ten take about 70 ms on a Pixel, without
  them it stays under 20 ms. Next to the ridge the ink fades into bare paper
  (`ridgeCover`): letters squeezed there into less than a pixel showed up as a dotted
  line along the fold. No per-strip `saveLayer`,
  dynamic blur, `RenderEffect` or API 28+ shadow call is needed on Android 8.
- Read gesture progress in drawing and layer callbacks. The half-page change
  of `currentPage` does not change the logical sheet or its continuous progress.
  Standard Compose animation timing respects the system animator duration scale.
- Latch the owned sheet pair and direction in `PageCurlGesture`. Freeze the
  grip on UP and animate from that same geometry; a finger gesture never starts
  Pager's fling. A cancelled/pinch gesture returns to its origin, and returning
  to the outer edge cannot turn the next or previous sheet. Resetting for a seek
  cancels the outstanding settle job so it cannot navigate later. Programmatic
  Pager animations retain `PageCurlSession` and its endpoint overshoot guard.
  New pointer input and repeated accessibility page actions finish the pending
  release target first, so they start from the newly selected page.
- Restore page-left/right, scroll-by and scroll-to-index accessibility actions
  explicitly when disabling Pager's pointer scroll.

## Verification

`scripts/screens.sh page-curl all` films real touches: a side pull, a corner, a
cancelled pull from the middle, a page coming back and an edge tap.
`PageCurlGesturesTest` sends touches to a real pager and checks the page they end
on: quick swipes, a tremble, throwing back, resting releases, a second thumb, a
pinch, swipes without waiting and the end of the book.

`PageCurlGeometryTest` checks flat endpoints, perspective and the reverse face,
the catch-up limit, the returning ridge, the soft first lift, finger tracking at all four corners, vertical motion, release, top/bottom and
RTL symmetry, text-height grabs (including both sides of the former zone
boundaries), strip continuity, cancellation, buffer reuse, page-index changes,
the complete fixed spine, book edges and finite coordinates at narrow, landscape
and large viewport sizes. `PageCurlSessionTest` replays release's idle gap on
both sides of the half-page swap, checks identical held/released vertices,
continued progress, cancellation and adjacent-page overshoot suppression. The
corner-up-then-right regression checks reachable grip coordinates, monotonic
vertical motion, a fixed pair while held, identical held/released vertices,
commit/cancel, book boundaries and interruption by programmatic navigation.
Contact-limit jitter checks positive curvature and shadow, stable radius and
nonsingular source/projected strips. Interior-height settling checks that the
remaining corner is below one pixel before the final frame, while the complete
spine remains fixed through unfolding in portrait, narrow and landscape sizes.
`PageCurlMotionTest` samples Compose's actual animation values at 60/120 Hz,
checks gradual tap/resting-release starts, retention of a moving finger's speed
in both directions, bounded monotone commit/cancel paths even at extreme speeds,
gentle terminal braking and the horizontal/vertical release-speed projection.
Session tests also cover interruption at early/middle/late settling in both
reading directions, commit and cancellation, 30 immediate forward/reverse turns,
cancelled jobs and stale finish callbacks, partial Pager positions and rapid taps
before the first visible frame of a programmatic animation.
The geometry tests also bound the initial corner displacement when a small
vertical movement inside the page first crosses touch slop.
The CLI build verifies integration, not the phone's graphics driver or frame rate.

Owner phone checks: slow drags from upper/middle/lower text heights and the actual
top/bottom corners, bottom-right pull upward then back to the right without UP,
release before and after the halfway point, fast reversals,
successive swipes and edge taps without waiting for settling, reversing the next
gesture while the previous one is still settling,
held corner near its reach limit, final cancellation frames from an interior
text-height grab,
forward/back edge taps, volume keys,
the page/chapter footer moving with its sheet and showing the neighbour's number,
chapter boundaries, last page and completion, Light/Beige/OLED, RTL books, images,
footnotes, selection auto-advance, oversized tables, rotation and animator scale 0.
