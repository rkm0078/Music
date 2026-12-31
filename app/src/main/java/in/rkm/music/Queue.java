package in.rkm.music;

import java.util.*;

final class Queue {
  List<Song> songs = Collections.emptyList();
  final ArrayList<Integer> order = new ArrayList<>();
  boolean shuffle, repeat;
  int index = -1;

  Song current() {
    return index < 0 ? null : songs.get(order.get(index));
  }

  void replace(List<Song> list, int selected) {
    songs = new ArrayList<>(list);
    order.clear();
    for (int i = 0; i < songs.size(); i++) order.add(i);
    index = selected >= 0 && selected < list.size() ? selected : -1;
    if (shuffle) randomize();
  }

  void randomize() {
    if (index < 0) return;
    Collections.swap(order, 0, index);
    index = 0;
    Collections.shuffle(order.subList(1, order.size()));
  }

  void toggleShuffle() {
    shuffle = !shuffle;
    if (shuffle) randomize();
    else if (index >= 0) {
      index = order.get(index);
      Collections.sort(order);
    }
  }

  boolean advance(int by, boolean naturalEnd) {
    if (index < 0) return false;
    if (naturalEnd && repeat) return true;
    if (naturalEnd && index + 1 >= order.size()) return false;
    index = Math.floorMod(index + by, order.size());
    return true;
  }
}
