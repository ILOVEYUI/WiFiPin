package io.github.iloveyui.wifipin;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Print application-generated argument arrays for the emulator test only. No real credentials. */
public class EmulatorArgs {
  static String b(String s) {
    return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
  }

  public static void main(String[] a) {
    for (int type : new int[] {Net.PSK, Net.SAE, Net.OWE}) {
      String name = "样机 WiFi, " + type + " $x";
      for (String target : new String[] {"02:10:20:30:40:60", Net.AUTO}) {
        System.out.print(
            type
                + " "
                + b(name)
                + " "
                + target
                + " "
                + b(Net.input(name, type, Net.keyed(type) ? "example-test 123" : "")));
        for (String s : Net.updateArgs(type, target)) System.out.print(" " + b(s));
        System.out.println();
      }
    }
  }
}
