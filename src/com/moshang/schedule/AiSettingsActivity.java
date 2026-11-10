package com.moshang.schedule;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** AI 接口设置：任何 OpenAI 兼容服务都能接 */
public class AiSettingsActivity extends Activity {

    private AiConfig cfg;
    private float density;
    private TextView providerVal;
    private EditText baseField, keyField, modelField;
    private LinearLayout actRow;
    private TextView testBtn, statusText;
    private boolean keyVisible = false;
    private boolean testing = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cfg = AiConfig.load(this);
        density = getResources().getDisplayMetrics().density;
        setContentView(build());
    }

    private int dp(float v) { return Math.round(v * density); }

    private int c(int id) { return getResources().getColor(id); }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.window_bg));

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(16), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setContentDescription("返回");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });

        TextView title = new TextView(this);
        title.setText("AI 设置");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(c(R.color.text_primary));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        title.setLayoutParams(tlp);

        bar.addView(back);
        bar.addView(title);
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(4), dp(18), dp(28));

        TextView tip = new TextView(this);
        tip.setText("填任何 OpenAI 兼容接口（/chat/completions）即可。密钥只存在本机，不会上传到别处。");
        tip.setTextSize(12);
        tip.setTextColor(c(R.color.text_secondary));
        tip.setLineSpacing(dp(3), 1f);
        tip.setPadding(0, 0, 0, dp(14));
        body.addView(tip);

        // 服务商
        body.addView(label("服务商"));
        LinearLayout pRow = row();
        providerVal = new TextView(this);
        providerVal.setText(cfg.provider);
        providerVal.setTextSize(14);
        providerVal.setTextColor(c(R.color.text_primary));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        providerVal.setLayoutParams(plp);
        ImageView care = new ImageView(this);
        care.setImageResource(R.drawable.ic_caret_down);
        care.setLayoutParams(new LinearLayout.LayoutParams(dp(14), dp(14)));
        pRow.addView(providerVal);
        pRow.addView(care);
        pRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickProvider(); }
        });
        Press.attach(pRow);
        body.addView(pRow);

        // Base URL
        body.addView(label("接口地址（Base URL）"));
        baseField = field(cfg.base, InputType.TYPE_TEXT_VARIATION_URI, "https://api.deepseek.com/v1");
        body.addView(baseField);

        // API Key：可以切换成明文，填错了当场就能看见
        body.addView(label("API Key"));
        FrameLayout kWrap = new FrameLayout(this);
        kWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        kWrap.setBackgroundResource(R.drawable.bg_field);

        keyField = new EditText(this);
        keyField.setText(cfg.key);
        keyField.setHint("sk-...");
        keyField.setHintTextColor(c(R.color.text_tertiary));
        keyField.setTextColor(c(R.color.text_primary));
        keyField.setTextSize(14);
        keyField.setSingleLine(true);
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyField.setBackground(null);
        keyField.setPadding(dp(14), dp(12), dp(54), dp(12));
        kWrap.addView(keyField, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final ImageView eye = new ImageView(this);
        eye.setImageResource(R.drawable.ic_eye);
        eye.setColorFilter(c(R.color.text_tertiary));
        eye.setScaleType(ImageView.ScaleType.CENTER);
        eye.setContentDescription("显示或隐藏密钥");
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(
                dp(40), dp(40), Gravity.END | Gravity.CENTER_VERTICAL);
        elp.rightMargin = dp(6);
        eye.setLayoutParams(elp);
        eye.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                keyVisible = !keyVisible;
                keyField.setInputType(InputType.TYPE_CLASS_TEXT
                        | (keyVisible ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                keyField.setSelection(keyField.getText().length());
                eye.setImageResource(keyVisible ? R.drawable.ic_eye_off : R.drawable.ic_eye);
                eye.setColorFilter(c(keyVisible ? R.color.brand : R.color.text_tertiary));
            }
        });
        Press.attach(eye);
        kWrap.addView(eye);
        body.addView(kWrap);

        // 模型
        body.addView(label("模型名"));
        modelField = field(cfg.model, InputType.TYPE_CLASS_TEXT, "deepseek-chat");
        body.addView(modelField);

        body.addView(label("要读图片就换成这些模型"));
        LinearLayout vr1 = chipRow();
        LinearLayout vr2 = chipRow();
        vr2.setPadding(0, dp(6), 0, 0);
        vr1.addView(vchip("glm-4v-flash", "智谱"));
        vr1.addView(vchip("qwen-vl-max", "通义"));
        vr2.addView(vchip("gpt-4o-mini", "OpenAI"));
        vr2.addView(vchip("moonshot-v1-8k-vision-preview", "Kimi"));
        body.addView(vr1);
        body.addView(vr2);

        TextView note = new TextView(this);
        note.setText("提示：如果服务商给的地址已经带了 /chat/completions，直接整条粘进来也行。");
        note.setTextSize(11);
        note.setTextColor(c(R.color.text_tertiary));
        note.setPadding(dp(2), dp(10), dp(2), dp(18));
        body.addView(note);

        actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = dp(6);
        actRow.setLayoutParams(arlp);

        testBtn = new TextView(this);
        testBtn.setText("测试连接");
        testBtn.setTextSize(14);
        testBtn.setGravity(Gravity.CENTER);
        testBtn.setTextColor(c(R.color.text_primary));
        testBtn.setBackground(roundColor(c(R.color.segment_bg), 12));
        testBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1f));
        testBtn.setContentDescription("测试接口是否可用");
        testBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { testConn(); }
        });
        Press.attach(testBtn);

        TextView save = new TextView(this);
        save.setText("保存");
        save.setTextSize(15);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setTextColor(0xFFFFFFFF);
        save.setBackgroundResource(R.drawable.bg_btn_brand);
        save.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Theme.brand(this)));
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        svlp.leftMargin = dp(10);
        save.setLayoutParams(svlp);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSave(); }
        });
        Press.attach(save);

        actRow.addView(testBtn);
        actRow.addView(save);
        body.addView(actRow);

        // 测试结果就地显示，比 Toast 留得住
        statusText = new TextView(this);
        statusText.setTextSize(12);
        statusText.setTextColor(c(R.color.text_secondary));
        statusText.setLineSpacing(dp(3), 1f);
        statusText.setPadding(dp(2), dp(10), dp(2), 0);
        statusText.setVisibility(View.GONE);
        body.addView(statusText);

        sv.addView(body);
        root.addView(sv);
        return root;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(c(R.color.text_secondary));
        t.setPadding(dp(2), dp(10), dp(2), dp(6));
        return t;
    }

    private LinearLayout chipRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    /** 识图模型快捷键：点一下直接填进模型名输入框 */
    private View vchip(final String model, String who) {
        TextView t = new TextView(this);
        t.setText(model);
        t.setTextSize(11);
        t.setTextColor(c(R.color.text_primary));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(c(R.color.segment_bg));
        g.setCornerRadius(dp(14));
        t.setBackground(g);
        t.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        t.setContentDescription(model + " " + who);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                modelField.setText(model);
                Toast.makeText(AiSettingsActivity.this, "已填入 " + model + "，记得点保存", Toast.LENGTH_SHORT).show();
            }
        });
        Press.attach(t);
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundResource(R.drawable.bg_field);
        r.setPadding(dp(14), dp(13), dp(14), dp(13));
        r.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private EditText field(String value, int inputType, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setHintTextColor(c(R.color.text_tertiary));
        e.setTextColor(c(R.color.text_primary));
        e.setTextSize(14);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setBackgroundResource(R.drawable.bg_field);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private void pickProvider() {
        int cur = 0;
        for (int i = 0; i < AiConfig.PROVIDERS.length; i++) {
            if (AiConfig.PROVIDERS[i].equals(cfg.provider)) cur = i;
        }
        final String[] names = new String[AiConfig.PROVIDERS.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = i == AiConfig.PROVIDERS.length - 1 ? "自定义" : AiConfig.PROVIDERS[i];
        }
        new OptionSheet(this, "选择服务商", names, cur, new OptionSheet.OnPick() {
            public void onPick(int idx) {
                cfg.provider = AiConfig.PROVIDERS[idx];
                providerVal.setText(idx == AiConfig.PROVIDERS.length - 1 ? "自定义" : AiConfig.PROVIDERS[idx]);
                if (AiConfig.BASE[idx].length() > 0) {
                    baseField.setText(AiConfig.BASE[idx]);
                    modelField.setText(AiConfig.MODEL[idx]);
                }
            }
        }).showSheet();
    }

    private void doSave() {
        String base = baseField.getText().toString().trim();
        String model = modelField.getText().toString().trim();
        if (base.length() == 0) {
            showStatus("接口地址不能为空", true);
            baseField.requestFocus();
            return;
        }
        if (!base.startsWith("http")) {
            showStatus("接口地址要以 http:// 或 https:// 开头", true);
            baseField.requestFocus();
            return;
        }
        if (model.length() == 0) {
            showStatus("模型名不能为空，可点上面的快捷块填入", true);
            modelField.requestFocus();
            return;
        }
        cfg.base = base;
        cfg.key = keyField.getText().toString().trim();
        cfg.model = model;
        cfg.save(this);
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
        finish();
    }

    /** 发一条极短的请求，确认地址、密钥、模型三者都对得上 */
    private void testConn() {
        if (testing) return;
        String base = baseField.getText().toString().trim();
        String key = keyField.getText().toString().trim();
        String model = modelField.getText().toString().trim();
        if (base.length() == 0 || model.length() == 0) {
            showStatus("先把接口地址和模型名填上", true);
            return;
        }
        if (key.length() == 0) {
            showStatus("还没填 API Key", true);
            return;
        }

        testing = true;
        testBtn.setEnabled(false);
        testBtn.setAlpha(0.55f);
        testBtn.setText("测试中…");
        showStatus("正在连接 " + model + " …", false);

        final AiConfig t = new AiConfig();
        t.base = base;
        t.key = key;
        t.model = model;

        new Thread(new Runnable() {
            public void run() {
                String msg;
                boolean bad = false;
                try {
                    List<AiClient.Msg> h = new ArrayList<AiClient.Msg>();
                    h.add(new AiClient.Msg("user", "ping"));
                    AiClient.chat(t, "只回复两个字：收到", h);
                    msg = "连接正常，模型 " + t.model + " 可用。";
                } catch (AiClient.NoVisionException ex) {
                    msg = "连接正常（这个模型只是不支持读图）。";
                } catch (Exception ex) {
                    msg = "连接失败：" + ex.getMessage();
                    bad = true;
                }
                final String fMsg = msg;
                final boolean fBad = bad;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        testing = false;
                        testBtn.setEnabled(true);
                        testBtn.setAlpha(1f);
                        testBtn.setText(fBad ? "重试测试" : "测试连接");
                        showStatus(fMsg, fBad);
                    }
                });
            }
        }).start();
    }

    private void showStatus(String msg, boolean bad) {
        if (statusText == null) return;
        statusText.setVisibility(View.VISIBLE);
        statusText.setText(msg);
        statusText.setTextColor(bad ? 0xFFE85F5F : c(R.color.text_secondary));
    }

    private GradientDrawable roundColor(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.activity_back_in, R.anim.activity_back_out);
    }
}
