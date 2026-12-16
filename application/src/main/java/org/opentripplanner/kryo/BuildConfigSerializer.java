package org.opentripplanner.kryo;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.Serializer;
import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.framework.file.ConfigFileLoader;
import org.opentripplanner.standalone.config.framework.json.ConfigVariableResolver;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;

/**
 * This serializer is needed because there is no default constructor on the {@link BuildConfig}. The
 * build config is created passing in a JSON node. It save this internally and this is used to
 * serialize the build config. We serialize the JsonNode to a String and that is serialized instead
 * of the graph builder POJO it self. This make it easy to deserialize it by using the constructor.
 * <p>
 * We serialize the JsonNode, not the original JSON String. The {@code ${file:NAME}} and
 * {@code ${env:NAME}} directives are replaced in the text when it is read from the file system, so
 * they must not be replaced again. Variables like {@code ${NAME}} are kept in the JsonNode, so the
 * graph does not hold their values. They are resolved in the environment the graph is loaded in;
 * a missing variable is kept as is and logged, see {@link ConfigVariableResolver#KEEP_MISSING}.
 * Also, the JSON graph serialized string is normalized without comments, and extra whitespace.
 */
public class BuildConfigSerializer extends Serializer<BuildConfig> {

  public static final String SOURCE = "SerializedGraph";

  @Override
  public void write(Kryo kryo, Output output, BuildConfig object) {
    output.writeString(object.toJson());
  }

  @Override
  public BuildConfig read(Kryo kryo, Input input, Class<? extends BuildConfig> type) {
    var node = ConfigFileLoader.nodeFromSerializedString(input.readString(), SOURCE);
    return new BuildConfig(
      new NodeAdapter(node, SOURCE, ConfigVariableResolver.KEEP_MISSING),
      false
    );
  }
}
