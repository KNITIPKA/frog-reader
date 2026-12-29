package androidx.pdf.view.fastscroll

/**
 * Added by FrogReader. A thumb drawable that opens while it is held. It gets `state_pressed`, the place of the finger
 * as its hotspot, and through this interface the pixels left to travel on either side of its bounds.
 */
public interface FastScrollThumb {
    public fun setRoom(above: Int, below: Int)
}
