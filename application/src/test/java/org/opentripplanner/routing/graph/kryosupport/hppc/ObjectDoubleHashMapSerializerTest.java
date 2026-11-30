package org.opentripplanner.routing.graph.kryosupport.hppc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.routing.graph.kryosupport.KryoTestHelper.writeAndRead;

import com.carrotsearch.hppc.ObjectDoubleHashMap;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ObjectDoubleHashMapSerializerTest {

  @Test
  void roundTrip() {
    var map = new ObjectDoubleHashMap<String>();
    map.put("basement", -1);
    map.put("mezzanine", 0.5);
    map.put("bridge", 2);

    var read = writeAndRead(map);

    assertEquals(3, read.size());
    assertEquals(-1, read.get("basement"));
    assertEquals(0.5, read.get("mezzanine"));
    assertEquals(2, read.get("bridge"));
  }

  @Test
  void emptyMap() {
    var read = writeAndRead(new ObjectDoubleHashMap<String>());
    assertTrue(read.isEmpty());
  }

  @Test
  void keysKeepIdentityWithReferencesFromOutsideTheMap() {
    var key = new ArrayList<>(List.of("edge"));
    var map = new ObjectDoubleHashMap<List<String>>();
    map.put(key, -1);

    List<?> read = writeAndRead(List.of(key, map));

    var readKey = read.get(0);
    var readMap = (ObjectDoubleHashMap<?>) read.get(1);
    assertSame(readKey, readMap.keys().iterator().next().value);
  }
}
