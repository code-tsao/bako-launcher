package dev.bako.launcher;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ShortcutMoveTest {
  private final List<String> slots =
      new ArrayList<>(Arrays.asList("a", "b", "c", "d", "", "f", "", "h", "", "j"));

  @Test
  public void eachStepDisplacesItsNeighborUntilDrop() {
    ShortcutMove move = new ShortcutMove(0);
    assertTrue(move.moveTo(1));
    assertTrue(move.moveTo(2));
    assertEquals(0, move.origin);
    assertEquals(2, move.slot);
    assertEquals(1, move.sourceAt(0));
    assertEquals(2, move.sourceAt(1));
    assertEquals(0, move.sourceAt(2));

    move.commit(slots);
    assertEquals(Arrays.asList("b", "c", "a", "d", "", "f", "", "h", "", "j"), slots);
  }

  @Test
  public void reversingAcrossRowsRestoresTheOriginalOrder() {
    ShortcutMove move = new ShortcutMove(3);
    for (int dest : new int[] {8, 7, 8, 3}) {
      assertTrue(move.moveTo(dest));
      assertEquals(3, move.sourceAt(dest));
    }
    for (int i = 0; i < Nav.SLOT_COUNT; i++) assertEquals(i, move.sourceAt(i));
  }

  @Test
  public void everyDestinationKeepsEachSourceExactlyOnce() {
    for (int start = 0; start < Nav.SLOT_COUNT; start++) {
      ShortcutMove move = new ShortcutMove(start);
      for (int dest = 0; dest < Nav.SLOT_COUNT; dest++) {
        boolean changed = dest != move.slot;
        assertEquals(changed, move.moveTo(dest));
        assertEquals(start, move.sourceAt(dest));
        boolean[] seen = new boolean[Nav.SLOT_COUNT];
        for (int i = 0; i < Nav.SLOT_COUNT; i++) {
          int source = move.sourceAt(i);
          assertFalse(seen[source]);
          seen[source] = true;
        }
      }
    }
  }

  @Test
  public void invalidStepsLeaveThePreviewIntactEvenOverAnEmptySlot() {
    ShortcutMove move = new ShortcutMove(1);
    assertTrue(move.moveTo(6));
    assertFalse(move.moveTo(6));
    assertFalse(move.moveTo(-1));
    assertFalse(move.moveTo(Nav.SLOT_COUNT));
    assertEquals(6, move.slot);
    assertEquals(1, move.sourceAt(6));
    assertEquals(6, move.sourceAt(1));
    move.commit(slots);
    assertEquals(Arrays.asList("a", "", "c", "d", "", "f", "b", "h", "", "j"), slots);
  }
}
