package dev.bako.launcher;

import static dev.bako.launcher.Nav.*;

import java.util.*;

public final class NavTest {
  static int checks;

  static void check(boolean ok) {
    if (!ok) throw new AssertionError("case " + checks);
    checks++;
  }

  static void visit(int count, int preferred) {
    BitSet seen = new BitSet();
    ArrayDeque<Integer> q = new ArrayDeque<>();
    q.add(0);
    while (!q.isEmpty()) {
      int at = q.removeFirst();
      if (seen.get(at)) continue;
      seen.set(at);
      for (int dir = 0; dir < 4; dir++) {
        int next =
            grid(at, dir, count, dir == LEFT || dir == RIGHT ? preferred : at % LIBRARY_COLS);
        check(next >= 0 && next < count);
        if (dir == LEFT || dir == RIGHT) check(at / LIBRARY_COLS == next / LIBRARY_COLS);
        if (!seen.get(next)) q.add(next);
      }
    }
    check(seen.cardinality() == count);
  }

  @org.junit.Test
  public void remoteNavigationAndReordering() {
    checks = 0;
    for (int i = 1; i <= 160; i++) for (int pref = 0; pref < 6; pref++) visit(i, pref);
    for (int anchor = 0; anchor < 5; anchor++) {
      for (boolean editing : new boolean[] {false, true}) {
        Set<Integer> reached = new HashSet<>();
        reached.add(0);
        for (int n = 0; n < 13; n++)
          for (int at : new HashSet<>(reached))
            for (int d = 0; d < 4; d++) {
              int dest = home(at, d, anchor, editing);
              check(dest >= (editing ? 0 : ALL) && dest < 10);
              if (at >= 0 && (d == LEFT || d == RIGHT)) check(at / 5 == dest / 5);
              reached.add(dest);
            }
        check(reached.size() == (editing ? 10 : 13));
      }
    }
    check(home(0, RIGHT, 0, false) == 1);
    check(home(0, UP, 0, false) == ALL);
    check(home(2, DOWN, 0, false) == 7);
    check(home(9, RIGHT, 0, false) == 9);
    check(home(0, LEFT, 0, false) == 0);
    for (int origin = ALL; origin <= SLOT_COUNT; origin++) {
      boolean bottomSlot = origin >= 5 && origin <= 9;
      check(bottom(origin) == bottomSlot);
      for (int focused = 0; focused < 160; focused++)
        for (int dir = 0; dir < 4; dir++) {
          check(
              returnToShortcuts(origin, focused, dir) == (bottomSlot && dir == UP && focused < 6));
        }
    }
    List<String> order = new ArrayList<>(Arrays.asList("a", "b", "c", "", "x"));
    put(order, 3, "b");
    check(order.equals(Arrays.asList("a", "", "c", "b", "x")));
    put(order, 3, "a");
    check(order.equals(Arrays.asList("b", "", "c", "a", "x")));
    put(order, 2, "k");
    check(order.equals(Arrays.asList("b", "", "k", "a", "x")));
    check(allowRepeat(100, 80, 0) && !allowRepeat(110, 100, 1) && allowRepeat(225, 100, 10));
    for (int k = 1; k <= 10; k++) check(digit(k % 10) == k - 1);
    System.out.println(
        "PASS "
            + checks
            + " navigation checks. Home, bottom shortcuts, return from the drawer, selection mode,"
            + " 1 to 160 library items, digit shortcuts, swap and repeat limits.");
  }
}
