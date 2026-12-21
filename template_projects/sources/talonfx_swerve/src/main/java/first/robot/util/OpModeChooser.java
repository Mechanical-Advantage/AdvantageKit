// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.util;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.wpilib.driverstation.RobotState;
import org.wpilib.hardware.hal.RobotMode;
import org.wpilib.tunable.Selectable;
import org.wpilib.tunable.Tunable;
import org.wpilib.util.Color;

/**
 * Manages a chooser published as Driver Station OpMode options for a single {@link RobotMode}.
 *
 * @param <V> The value type associated with each option name.
 */
public class OpModeChooser<V> implements Supplier<V> {
  private final RobotMode mode;
  private final Map<Long, V> optionsById = new HashMap<>();
  private final Map<String, Long> idsByName = new HashMap<>();
  private String defaultChoice = null;

  /**
   * Creates a new OpModeChooser for the given robot mode.
   *
   * @param mode The robot mode to publish options under (e.g., {@link RobotMode#AUTONOMOUS}).
   */
  public OpModeChooser(RobotMode mode) {
    this.mode = mode;
  }

  /**
   * Creates a new OpModeChooser for the given robot mode and copies options from a {@link
   * Selectable}. Note that updates to the original Selectable will not affect this object.
   *
   * @param mode The robot mode to publish options under (e.g., {@link RobotMode#AUTONOMOUS}).
   * @param selectable The existing Selectable object.
   */
  @SuppressWarnings("unchecked")
  public OpModeChooser(RobotMode mode, Selectable<V> selectable) {
    this(mode);

    // Get options map
    Map<String, V> options = new HashMap<>();
    try {
      Field mapField = Selectable.class.getDeclaredField("m_map");
      mapField.setAccessible(true);
      options = (Map<String, V>) mapField.get(selectable);
    } catch (NoSuchFieldException
        | SecurityException
        | IllegalArgumentException
        | IllegalAccessException e) {
      e.printStackTrace();
    }

    // Get default option
    String defaultString = "";
    try {
      Field defaultField = Selectable.class.getDeclaredField("m_defaultChoice");
      defaultField.setAccessible(true);
      Tunable<String> defaultTunable = (Tunable<String>) defaultField.get(selectable);
      defaultString = defaultTunable.get();
    } catch (NoSuchFieldException
        | SecurityException
        | IllegalArgumentException
        | IllegalAccessException e) {
      e.printStackTrace();
    }

    // Add options
    for (Map.Entry<String, V> entry : options.entrySet()) {
      addInternal(entry.getKey(), "", "", null, null, entry.getValue());
      if (entry.getKey().equals(defaultString)) {
        defaultChoice = entry.getKey();
      }
    }
    RobotState.publishOpModes();
  }

  private void addInternal(
      String name,
      String group,
      String description,
      Color textColor,
      Color backgroundColor,
      V object) {
    Long existingId = idsByName.remove(name);
    if (existingId != null) {
      RobotState.removeOpMode(mode, name);
      optionsById.remove(existingId);
    }
    long id = RobotState.addOpMode(mode, name, group, description, textColor, backgroundColor);
    idsByName.put(name, id);
    optionsById.put(id, object);
  }

  /**
   * Adds the given object to the list of options.
   *
   * @param name The name of the option.
   * @param object The option object.
   */
  public void add(String name, V object) {
    add(name, "", "", null, null, object);
  }

  /**
   * Adds the given object to the list of options under a display group.
   *
   * @param name The name of the option.
   * @param group The display group name.
   * @param object The option object.
   */
  public void add(String name, String group, V object) {
    add(name, group, "", null, null, object);
  }

  /**
   * Adds the given object to the list of options with a group, description, and optional colors.
   *
   * @param name The name of the option.
   * @param group The display group name.
   * @param description The option description.
   * @param textColor The text color, or null for default.
   * @param backgroundColor The background color, or null for default.
   * @param object The option object.
   */
  public void add(
      String name,
      String group,
      String description,
      Color textColor,
      Color backgroundColor,
      V object) {
    addInternal(name, group, description, textColor, backgroundColor, object);
    RobotState.publishOpModes();
  }

  /**
   * Adds the given object to the list of options and marks it as the fallback default when no
   * option is selected on the Driver Station.
   *
   * @param name The name of the option.
   * @param object The option object.
   */
  public void addDefault(String name, V object) {
    add(name, object);
    setDefault(name);
  }

  /**
   * Adds the given object to the list of options under a display group and marks it as the fallback
   * default when no option is selected on the Driver Station.
   *
   * @param name The name of the option.
   * @param group The display group name.
   * @param object The option object.
   */
  public void addDefault(String name, String group, V object) {
    add(name, group, object);
    setDefault(name);
  }

  /**
   * Removes the option with the given name. If the removed option is the default, the default is
   * reset.
   *
   * @param name The name of the option.
   */
  public void remove(String name) {
    Long id = idsByName.remove(name);
    if (id != null) {
      RobotState.removeOpMode(mode, name);
      optionsById.remove(id);
      if (name.equals(defaultChoice)) {
        defaultChoice = null;
      }
      RobotState.publishOpModes();
    }
  }

  /**
   * Marks the given option as the fallback default when no option is selected on the Driver
   * Station.
   *
   * @param name The name of the option.
   */
  public void setDefault(String name) {
    defaultChoice = name;
  }

  /** Clears all options registered by this chooser and resets the default. */
  public void clear() {
    for (String name : idsByName.keySet()) {
      RobotState.removeOpMode(mode, name);
    }
    idsByName.clear();
    optionsById.clear();
    defaultChoice = null;
    RobotState.publishOpModes();
  }

  /**
   * Returns the selected option for this chooser's {@link RobotMode}. If none is selected (or a
   * different {@link RobotMode} is active), returns the default option, or {@code null} if no
   * default is set.
   *
   * @return The value for the selected option.
   */
  @Override
  public V get() {
    long selectedId = RobotState.getOpModeId();
    if (optionsById.containsKey(selectedId)) {
      return optionsById.get(selectedId);
    }
    Long defaultId = defaultChoice != null ? idsByName.get(defaultChoice) : null;
    return defaultId != null ? optionsById.get(defaultId) : null;
  }

  /**
   * Returns the selected option for this chooser's {@link RobotMode}. If none is selected (or a
   * different {@link RobotMode} is active), returns the default option, or {@code null} if no
   * default is set.
   *
   * @return The value for the selected option.
   */
  public V getSelected() {
    return get();
  }
}
