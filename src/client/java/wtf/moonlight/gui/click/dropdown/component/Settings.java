package wtf.moonlight.gui.click.dropdown.component;
import wtf.moonlight.module.values.impl.CatalogValue;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;



import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.component.impl.BooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ColorPickerComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MessageListComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ModeComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MultiBooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.RangeSliderComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.SliderComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.StringComponent;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.LoadoutValue;
import wtf.moonlight.module.values.impl.MessageListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;

/** 设置值 → Dropdown 组件（模块设置栏与 HUD 编辑器的元素设置共用）。 */
public final class Settings {
   private Settings() {
   }

   public static Component componentFor(Value value) {
      if (value instanceof CatalogValue catalogValue) {
         return new CatalogComponent(catalogValue);
      } else if (value instanceof BoolValue boolValue) {
         return new BooleanComponent(boolValue);
      } else if (value instanceof ColorValue colorValue) {
         return new ColorPickerComponent(colorValue);
      } else if (value instanceof RangeValue rangeValue) {
         return new RangeSliderComponent(rangeValue);
      } else if (value instanceof SliderValue sliderValue) {
         return new SliderComponent(sliderValue);
      } else if (value instanceof LoadoutValue loadoutValue) {
         return loadoutValue.kind() == LoadoutValue.Kind.INV_MANAGER
            ? new wtf.moonlight.gui.click.dropdown.component.impl.LoadoutTreeCard(loadoutValue)
            : new wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent(loadoutValue);
      } else if (value instanceof ListValue mode) {
         return new ModeComponent(mode);
      } else if (value instanceof MultiBoolValue multiBoolValue) {
         return new MultiBooleanComponent(multiBoolValue);
      } else if (value instanceof MessageListValue messageList) {
         return new MessageListComponent(messageList);
      } else if (value instanceof wtf.moonlight.module.values.impl.KeyValue keyValue) {
         return new wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent(keyValue);
      } else if (value instanceof wtf.moonlight.module.values.impl.ButtonValue buttonValue) {
         return new wtf.moonlight.gui.click.dropdown.component.impl.ButtonComponent(buttonValue);
      } else if (value instanceof wtf.moonlight.module.values.impl.LabelValue labelValue) {
         return new wtf.moonlight.gui.click.dropdown.component.impl.LabelComponent(labelValue);
      } else {
         return value instanceof StringValue textValue ? new StringComponent(textValue) : null;
      }
   }
}
