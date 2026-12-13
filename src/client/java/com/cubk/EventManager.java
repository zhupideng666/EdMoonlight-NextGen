package com.cubk;

import com.cubk.impl.Event;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class EventManager {
  /** Gametest only: told which handler cancelled an event. Null (off) in normal play. */
   public static volatile java.util.function.BiConsumer<Event, Method> CANCEL_TRACE;
   private final Map<Method, Class<?>> registeredMethodMap = new ConcurrentHashMap<>();
   private final Map<Method, Object> methodObjectMap = new ConcurrentHashMap<>();
   private final Map<Class<? extends Event>, List<Method>> priorityMethodMap = new ConcurrentHashMap<>();
   private static final Comparator<Method> EVENT_HANDLER_COMPARATOR = Comparator.comparingInt(it -> {
      EventPriority priority = it.getAnnotation(EventPriority.class);
      return priority != null ? priority.value() : 10;
   });

   public void register(Object... obj) {
      for (Object object : obj) {
         this.register(object);
      }
   }

   public void register(Object obj) {
      Class<?> clazz = obj.getClass();
      Method[] methods = clazz.getDeclaredMethods();

      for (Method method : methods) {
         Annotation[] annotations = method.getDeclaredAnnotations();

         for (Annotation annotation : annotations) {
            if (annotation.annotationType() == EventTarget.class && method.getParameterTypes().length == 1) {
               this.registeredMethodMap.put(method, method.getParameterTypes()[0]);
               this.methodObjectMap.put(method, obj);
               Class<? extends Event> eventClass = method.getParameterTypes()[0].asSubclass(Event.class);
               method.setAccessible(true);
               List<Method> methodList = this.priorityMethodMap.computeIfAbsent(eventClass, k -> new CopyOnWriteArrayList<>());
  // 重复注册不再叠加同一个方法，否则一个事件会被同一模块处理多次，且 unregister 只能去掉一份
               if (!methodList.contains(method)) {
                  methodList.add(method);
                  methodList.sort(EVENT_HANDLER_COMPARATOR);
               }
            }
         }
      }
   }

   public void unregister(Object obj) {
      Class<?> clazz = obj.getClass();
      Method[] methods = clazz.getDeclaredMethods();

      for (Method method : methods) {
         if (this.registeredMethodMap.containsKey(method)) {
            this.registeredMethodMap.remove(method);
            this.methodObjectMap.remove(method);
            Class<? extends Event> eventClass = method.getParameterTypes()[0].asSubclass(Event.class);
            List<Method> priorityMethods = this.priorityMethodMap.get(eventClass);
            if (priorityMethods != null) {
               priorityMethods.removeIf(method::equals);
            }
         }
      }
   }

   public Event call(Event event) {
      Class<? extends Event> eventClass = (Class<? extends Event>)event.getClass();
      List<Method> methods = this.priorityMethodMap.get(eventClass);
      if (methods != null && !methods.isEmpty()) {
         for (Method method : methods) {
            Object obj = this.methodObjectMap.get(method);
  // the module was unregistered (disabled) while this event was being dispatched from another thread
            if (obj == null) {
               continue;
            }
            try {
               boolean before = CANCEL_TRACE != null && event instanceof com.cubk.impl.Cancellable c && c.isCancelled();
               method.invoke(obj, event);
               java.util.function.BiConsumer<Event, Method> trace = CANCEL_TRACE;
               if (trace != null && !before && event instanceof com.cubk.impl.Cancellable c && c.isCancelled()) {
                  trace.accept(event, method);
               }
            } catch (Exception var8) {
               logHandlerException(eventClass, method, var8);
            }

         }
      }

      return event;
   }

   private void logHandlerException(Class<? extends Event> eventClass, Method method, Exception e) {
      Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
      String key = method.getDeclaringClass().getName() + "#" + method.getName() + "@" + cause.getClass().getName();
      if (loggedExceptions.add(key)) {
         System.err.println(
            "[EventManager] Handler " + method.getDeclaringClass().getSimpleName() + "." + method.getName()
               + " threw while handling " + eventClass.getSimpleName()
               + " (further identical failures will not be logged):"
         );
         cause.printStackTrace();
      }
   }

   private final java.util.Set<String> loggedExceptions = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
}
