package wtf.moonlight.command.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import wtf.moonlight.command.Command;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

public class ModuleCommand extends Command {
   private final Module module;
   private final List<Value> values;

   public ModuleCommand(Module module, List<Value> values) {
      this.module = module;
      this.values = values;
   }

   @Override
   public String getUsage() {
      return this.module.getName().replace(" ", "").toLowerCase(Locale.ROOT) + " <设置> <值>";
   }

   @Override
   public String[] getAliases() {
      return new String[]{this.module.getName()};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         List<String> names = new ArrayList<>();

         for (Value value : this.values) {
            names.add(value.getName());
         }

         return names;
      }

      if (args.length == 2) {
         Value value = this.module.getValue(args[0]);
         if (value instanceof ListValue listValue) {
            return Arrays.asList(listValue.getModes());
         }

         if (value instanceof MultiBoolValue multiBoolValue) {
            List<String> names = new ArrayList<>();

            for (BoolValue option : multiBoolValue.getValues()) {
               names.add(option.getName());
            }

            return names;
         }
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] args) {
      if (args.length == 1) {
         this.usage();
         return;
      }

      Value value = this.module.getValue(args[1]);
      if (value == null) {
         this.error("未找到设置：" + args[1] + "。");
         return;
      }

      if (value instanceof BoolValue boolValue) {
         boolean newValue = !boolValue.get();
         boolValue.set(newValue);
         this.success(this.module.getName() + " · " + args[1] + " 已" + (newValue ? "开启" : "关闭") + "。");
         return;
      }

      if (args.length < 3) {
         String options = value instanceof ListValue modeValue
            ? String.join("|", modeValue.getModes())
            : "值";
         this.usage(this.module.getName().replace(" ", "") + " " + args[1] + " <" + options + ">");
         return;
      }

      try {
         if (value instanceof ColorValue colorValue) {
            colorValue.setValue(new Color(Integer.parseInt(args[2])));
            this.success(this.module.getName() + " · " + args[1] + " 已设为 "
               + String.format("#%08X", colorValue.getValue().getRGB()) + "。");
         } else if (value instanceof SliderValue sliderValue) {
            sliderValue.setValue(Float.parseFloat(args[2]));
            this.success(this.module.getName() + " · " + args[1] + " 已设为 " + sliderValue.getValue() + "。");
         } else if (value instanceof MultiBoolValue multiBoolValue) {
            for (BoolValue option : multiBoolValue.getValues()) {
               if (Objects.equals(option.getName(), args[2])) {
                  boolean newValue = !option.get();
                  option.set(newValue);
                  this.success(this.module.getName() + " · " + args[1] + " · " + option.getName()
                     + " 已" + (newValue ? "开启" : "关闭") + "。");
                  return;
               }
            }

            this.error("未找到选项：" + args[2] + "。");
         } else if (value instanceof ListValue modeValue) {
            modeValue.setValue(args[2]);
            this.success(this.module.getName() + " · " + args[1] + " 已设为 " + modeValue.getValue() + "。");
         }
      } catch (NumberFormatException exception) {
         this.error("无效的数值：" + args[2] + "。");
      }
   }
}
