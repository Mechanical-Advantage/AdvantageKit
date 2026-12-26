---
sidebar_position: 2
---

# Input Annotations {#annotation-logging}

AdvantageKit includes a compile-time annotation processor (`akit-processor`) that generates boilerplate for [IO interfaces](./io-interfaces):

- **`@AutoLog`**: Generates `toLog`, `fromLog`, and `clone` implementations for an inputs class.
- **`@GenerateBlank`**: Generates a blank no-op implementation of an IO interface for log replay or stubbed simulation hardware.

The [AdvantageKit template projects](/getting-started/template-projects) are a useful reference for how to use both annotations in a full project.

## Auto-Logged Inputs (`@AutoLog`) {#autolog}

By adding the `@AutoLog` annotation to your inputs class, AdvantageKit will automatically generate a subclass implementing `LoggableInputs` (`toLog` and `fromLog`) and `Cloneable`. All [data types](../supported-types.md) are supported with the exception of mechanism states. Loggable inputs can also be nested and used as fields.

For example:

```java
@AutoLog
public class MyInputs {
    public double myNumber = 0.0;
    public Pose2d myPose = new Pose2d();
    public MyEnum myEnum = MyEnum.VALUE;
}
```

This will generate the following class:

```java
public class MyInputsAutoLogged extends MyInputs implements LoggableInputs, Cloneable {
    @Override
    public void toLog(LogTable table) {
        table.put("MyNumber", myNumber);
        table.put("MyPose", myPose);
        table.put("MyEnum", myEnum);
    }

    @Override
    public void fromLog(LogTable table) {
        myNumber = table.get("MyNumber", myNumber);
        myPose = table.get("MyPose", myPose);
        myEnum = table.get("MyEnum", myEnum);
    }

    public MyInputsAutoLogged clone() {
        MyInputsAutoLogged copy = new MyInputsAutoLogged();
        copy.myNumber = this.myNumber;
        copy.myPose = this.myPose;
        copy.myEnum = this.myEnum;
        return copy;
    }
}
```

Note that you should instantiate the `<ClassName>AutoLogged` class rather than your annotated class.

:::tip
We recommend initializing all input fields with non-null default values (e.g. `0.0`, `new Pose2d()`, `new double[0]`). Default values are **required** for `Measure` fields, since `Measure` values cannot be reconstructed during log replay without a default value to specify the unit.
:::

### Units {#units}

To ensure that AdvantageScope will correctly [visualize unit data](https://docs.advantagescope.org/tab-reference/line-graph/units), units can be specified by modifying the field name or using a `Measure` object.

:::info
Unlike when logged as [outputs](/features/recording-outputs/#units), `Measure` values in an inputs class are always logged using the **base unit** and not the user-specified unit (e.g. distances will always be logged in meters). This ensures that unit differences between IO implementations are not reflected in the logged data.

`Measure` fields in an inputs class must be initialized with a non-null default value (e.g. `Meters.of(0.0)`) so that log replay knows which unit to use when reading the value back.
:::

```java
@AutoLog
public class MyInputs {
    public double myDistanceMeters = 0.0;
    public Distance myDistance = Meters.of(0.0);
}
```

## Blank IO Implementations (`@GenerateBlank`) {#generate-blank}

By adding the `@GenerateBlank` annotation to an IO interface (or alternatively an IO abstract class), AdvantageKit will automatically generate a blank no-op implementation named `<InterfaceName|AbstractClassName>Blank` in the same package. This allows you to instantiate a dummy IO implementation for log replay or stubbed simulation hardware without adding `default` method bodies to the interface itself, preserving compile-time checks that real and simulated IO implementations implement every required method.

For example:

```java
@GenerateBlank
public interface MyIO {
    @AutoLog
    public static class MyIOInputs {
        public double positionRad = 0.0;
    }

    public void updateInputs(MyIOInputs inputs);

    public void setVoltage(double volts);
}
```

This will generate the following class:

```java
public class MyIOBlank implements MyIO {
    @Override
    public void updateInputs(MyIOInputs inputs) {}

    @Override
    public void setVoltage(double volts) {}
}
```

All non-`default` methods on an interface/all `abstract` methods on an abstract class annotated with `@GenerateBlank` must return `void`, which is consistent with the recommended data flow for log replay (where all input data flows through `updateInputs`). Any `default` methods declared on the interface are preserved by the generated blank class.
