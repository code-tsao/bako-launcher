package dev.bako.launcher;

import java.util.ArrayList;
import java.util.List;

/** Preview a permutation of the original slots, including distinct empty slots. */
final class ShortcutMove {
  final int origin;
  int slot;
  private final int[] sources = new int[Nav.SLOT_COUNT];

  ShortcutMove(int origin) {
    if (origin < 0 || origin >= sources.length) throw new IllegalArgumentException("Invalid slot");
    this.origin = slot = origin;
    for (int i = 0; i < sources.length; i++) sources[i] = i;
  }

  int sourceAt(int index) {
    return sources[index];
  }

  boolean moveTo(int destination) {
    if (destination < 0 || destination >= sources.length || destination == slot) return false;
    sources[slot] = sources[destination];
    sources[destination] = origin;
    slot = destination;
    return true;
  }

  void commit(List<String> shortcuts) {
    List<String> original = new ArrayList<>(shortcuts);
    for (int i = 0; i < sources.length; i++) shortcuts.set(i, original.get(sources[i]));
  }
}
