package wtf.moonlight.command.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;

public class ModuleCommand extends Command {
   private final Module module;
   private final List<Value> values;

   public ModuleCommand(Module module, List<Value> values) {
      this.module = module;
      this.values = values;
   }

   @Override
   public String getUsage() {
      return this.module.getName().toLowerCase(Locale.getDefault()) + " <setting> <value>";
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
   public void execute(String[] args) throws CommandExecutionException {
      if (args.length == 1) {
         DebugUtil.sendMessage("Usage: " + this.getUsage());
      } else {
         Value value = this.module.getValue(args[1]);
         if (value != null) {
            if (value instanceof BoolValue boolValue) {
               boolean newValue = !boolValue.get();
               boolValue.set(newValue);
               DebugUtil.sendMessage(this.module.getName() + " " + args[1] + " was toggled " + (newValue ? "§8on" : "§8off") + ".");
            } else {
               if (args.length < 3) {
                  if (value instanceof SliderValue || value instanceof ColorValue) {
                     DebugUtil.sendMessage(args[1].toLowerCase() + " <value>");
                  } else if (value instanceof ListValue modeValue) {
                     DebugUtil.sendMessage(
                        args[1].toLowerCase()
                           + " <"
                           + Arrays.stream(modeValue.getModes()).map(String::toLowerCase).reduce((s1, s2) -> s1 + "/" + s2).orElse("")
                           + ">"
                     );
                  }

                  return;
               }

               if (value instanceof ColorValue colorValue) {
                  colorValue.setValue(new Color(Integer.parseInt(args[2])));
                  DebugUtil.sendMessage(this.module.getName() + " " + args[1] + " was set to " + colorValue.getValue() + ".");
               } else if (value instanceof SliderValue sliderValue) {
                  sliderValue.setValue(Float.parseFloat(args[2]));
                  DebugUtil.sendMessage(this.module.getName() + " " + args[1] + " was set to " + sliderValue.getValue() + ".");
               } else if (value instanceof MultiBoolValue multiBoolValue) {
                  multiBoolValue.getValues().forEach(boolValuex -> {
                     if (Objects.equals(boolValuex.getName(), args[2])) {
                        boolean newValue = !boolValuex.get();
                        boolValuex.set(newValue);
                        DebugUtil.sendMessage(this.module.getName() + " " + args[1] + " was set to " + boolValuex.get() + ".");
                     }
                  });
               } else if (value instanceof ListValue modeValue) {
                  modeValue.setValue(args[2]);
                  DebugUtil.sendMessage(this.module.getName() + " " + args[1] + " was set to " + modeValue.getValue() + ".");
               }
            }
         }
      }
   }
}
