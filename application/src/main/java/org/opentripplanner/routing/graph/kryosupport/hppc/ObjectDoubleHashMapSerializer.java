package org.opentripplanner.routing.graph.kryosupport.hppc;

import com.carrotsearch.hppc.ObjectDoubleHashMap;
import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.Serializer;
import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;

/// Direct Kryo serializer for HPPC's [ObjectDoubleHashMap], replacing the default
/// reflection-based field serialization.
///
/// The entries are written in the map's iteration order. Unlike integer keys, arbitrary object
/// keys have no natural order, so the serialized form depends on the hash codes of the keys, as it
/// does for a `java.util.HashMap`.
class ObjectDoubleHashMapSerializer extends Serializer<ObjectDoubleHashMap<?>> {

  @Override
  public void write(Kryo kryo, Output output, ObjectDoubleHashMap<?> map) {
    output.writeVarInt(map.size(), true);
    for (var cursor : map) {
      kryo.writeClassAndObject(output, cursor.key);
      output.writeDouble(cursor.value);
    }
  }

  @Override
  @SuppressWarnings({ "unchecked", "rawtypes" })
  public ObjectDoubleHashMap<?> read(
    Kryo kryo,
    Input input,
    Class<? extends ObjectDoubleHashMap<?>> type
  ) {
    int size = input.readVarInt(true);
    ObjectDoubleHashMap map = new ObjectDoubleHashMap(size);
    // Register the map before reading the keys, so keys referencing back to the map resolve.
    kryo.reference(map);
    for (int i = 0; i < size; i++) {
      var key = kryo.readClassAndObject(input);
      map.put(key, input.readDouble());
    }
    return map;
  }
}
