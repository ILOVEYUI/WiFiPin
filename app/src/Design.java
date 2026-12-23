package io.github.iloveyui.wifipin;

import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

class Design extends Activity {
  static final int PAPER = 0xfff3f6f8,
      WHITE = Color.WHITE,
      INK = 0xff142f3c,
      MUTED = 0xff556e7b,
      JADE = 0xff00796b,
      LIME = 0xffbaf5d7,
      MINT = 0xffe1f5ed,
      RULE = 0xffdee7eb,
      SOFT = 0xffe8eff2,
      AMBER = 0xff995318;
  static final int MATCH = -1, WRAP = -2;

  String securityLabel(int type) {
    switch (type) {
      case Net.OPEN:
        return getString(R.string.open_security);
      case Net.OWE:
        return getString(R.string.enhanced_open);
      case Net.PSK:
        return "WPA2";
      case Net.SAE:
        return "WPA3";
      default:
        return getString(R.string.read_only);
    }
  }

  String details(Net.Point p) {
    String band = p.band();
    StringBuilder text =
        new StringBuilder(band.isEmpty() ? getString(R.string.band_unknown) : band);
    if (p.channel() > 0) text.append(" · ").append(getString(R.string.channel, p.channel()));
    if (p.signal < 0 && p.signal > -120) text.append(" · ").append(p.signal).append(" dBm");
    return text.toString();
  }

  int d(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(boolean row) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(row ? 0 : 1);
    if (row) l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  void add(LinearLayout p, View c, int width, int height, float weight, int top) {
    LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(width, height, weight);
    a.topMargin = d(top);
    p.addView(c, a);
  }

  void stack(LinearLayout p, View c, int gap) {
    add(p, c, MATCH, WRAP, 0, gap);
  }

  void flex(LinearLayout p, View c) {
    add(p, c, 0, WRAP, 1, 0);
  }

  void pad(View v, int x, int y) {
    v.setPadding(d(x), d(y), d(x), d(y));
  }

  TextView label(String value, int sp, int color, boolean strong) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(sp);
    t.setTextColor(color);
    t.setTypeface(Typeface.create("sans-serif", strong ? Typeface.BOLD : Typeface.NORMAL));
    t.setIncludeFontPadding(false);
    t.setLineSpacing(d(2), 1.02f);
    t.setGravity(Gravity.CENTER_VERTICAL);
    return t;
  }

  TextView idLabel(String value, int sp, int color) {
    TextView t = label(value, sp, color, true);
    t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
    t.setSingleLine(true);
    t.setAutoSizeTextTypeUniformWithConfiguration(10, sp, 1, TypedValue.COMPLEX_UNIT_SP);
    return t;
  }

  GradientDrawable shape(int bg, int radius, int edge) {
    GradientDrawable s = new GradientDrawable();
    s.setColor(bg);
    s.setCornerRadius(d(radius));
    if (edge != 0) s.setStroke(Math.max(1, d(1)), edge);
    return s;
  }

  void action(View v, int bg, int radius, int edge, Runnable r) {
    v.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(0x23027c68), shape(bg, radius, edge), shape(WHITE, radius, 0)));
    v.setFocusable(true);
    v.setClickable(true);
    v.setOnClickListener(x -> r.run());
  }

  TextView button(String s, int bg, int color, Runnable r) {
    TextView t = label(s, 14, color, true);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(d(44));
    pad(t, 11, 7);
    action(t, bg, 13, 0, r);
    return t;
  }

  void smallGap(LinearLayout l, int width) {
    add(l, new Space(this), d(width), 1, 0, 0);
  }

  class Glyph extends View {
    final String icon;
    final int color;

    Glyph(String key, int tint) {
      super(Design.this);
      icon = key;
      color = tint;
    }

    protected void onDraw(Canvas c) {
      super.onDraw(c);
      float unit =
          Math.min(
                  getWidth() - getPaddingLeft() - getPaddingRight(),
                  getHeight() - getPaddingTop() - getPaddingBottom())
              / 24f;
      c.translate((getWidth() - 24 * unit) / 2, (getHeight() - 24 * unit) / 2);
      c.scale(unit, unit);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      p.setStrokeWidth(2f);
      p.setColor(color);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
      Path a = new Path();
      switch (icon) {
        case "help":
          c.drawCircle(12, 12, 9.2f, p);
          a.moveTo(9.1f, 9.3f);
          a.cubicTo(9.4f, 5.4f, 15.8f, 5.7f, 15, 9.9f);
          a.cubicTo(14.8f, 11.7f, 12, 11.9f, 12, 14);
          c.drawPath(a, p);
          c.drawPoint(12, 17, p);
          break;
        case "refresh":
          c.drawArc(4, 4, 20, 20, 10, 304, false, p);
          a.moveTo(18, 3);
          a.lineTo(18, 7);
          a.lineTo(14, 7);
          c.drawPath(a, p);
          break;
        case "auto":
          a.moveTo(3, 8);
          a.lineTo(20, 8);
          a.lineTo(16, 4);
          a.moveTo(21, 16);
          a.lineTo(4, 16);
          a.lineTo(8, 20);
          c.drawPath(a, p);
          break;
        case "checked":
          p.setStyle(Paint.Style.FILL);
          c.drawCircle(12, 12, 10, p);
          p.setColor(WHITE);
          p.setStyle(Paint.Style.STROKE);
          a.moveTo(7.5f, 12);
          a.lineTo(10.5f, 15);
          a.lineTo(16.5f, 9);
          c.drawPath(a, p);
          break;
        case "circle":
          p.setStrokeWidth(1.6f);
          c.drawCircle(12, 12, 9, p);
          break;
        default:
          p.setStrokeWidth(2.2f);
          c.drawArc(-3, 5, 27, 35, 230, 80, false, p);
          c.drawArc(1.5f, 9.5f, 22.5f, 30.5f, 230, 80, false, p);
          c.drawArc(6, 14, 18, 26, 230, 80, false, p);
          p.setStrokeWidth(3.1f);
          c.drawPoint(12, 19.5f, p);
      }
    }
  }

  class Panel extends LinearLayout {
    Panel() {
      super(Design.this);
      setOrientation(VERTICAL);
      setWillNotDraw(false);
      GradientDrawable g =
          new GradientDrawable(
              GradientDrawable.Orientation.TL_BR, new int[] {0xff10364b, 0xff07545a, 0xff086f63});
      g.setCornerRadius(d(23));
      setBackground(g);
      setClipToOutline(true);
      setPadding(d(19), d(17), d(19), d(16));
    }

    protected void onDraw(Canvas c) {
      super.onDraw(c);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      float x = getWidth() - d(22), y = d(27);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(d(1));
      for (int i = 0; i < 5; i++) {
        p.setColor(0x17b9ffdb);
        c.drawCircle(x, y, d(44 + i * 19), p);
      }
      p.setStyle(Paint.Style.FILL);
      p.setColor(0x0df6fffe);
      c.drawCircle(x, y, d(63), p);
    }
  }

  TextView badge(String s, int fill, int fg) {
    TextView v = label(s, 11, fg, true);
    v.setGravity(Gravity.CENTER);
    pad(v, 8, 4);
    v.setBackground(shape(fill, 12, 0));
    return v;
  }

  void showMessage(String title, String text) {
    if (!isFinishing() && !isDestroyed())
      new AlertDialog.Builder(this)
          .setTitle(title)
          .setMessage(text)
          .setPositiveButton(R.string.ok, null)
          .show();
  }
}
