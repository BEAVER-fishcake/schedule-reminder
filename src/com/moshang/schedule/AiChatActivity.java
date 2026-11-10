package com.moshang.schedule;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 和 AI 对话添加日程：说人话 / 传张图 → 解析成日程 → 预览 → 一键写入 */
public class AiChatActivity extends Activity {

    private static final int REQ_PICK = 4101;
    private static final String PREF_UI = "schedule_ai_ui";

    private Store store;
    private AiConfig cfg;
    private float density;

    private LinearLayout bubbles;
    private ScrollView scroll;
    private EditText input;
    private TextView send;
    private ImageView pick;
    private LinearLayout bottom;

    private LinearLayout attachBar;
    private ImageView attachThumb;
    private TextView attachInfo;

    /** 待发送图片的 data URL；null 表示这条消息不带图 */
    private String pendingImage;
    private Bitmap pendingThumb;
    private boolean attaching = false;

    private final List<AiClient.Msg> history = new ArrayList<AiClient.Msg>();
    private boolean busy = false;

    /** 重试时不重复画一条用户气泡 */
    private boolean suppressUserBubble = false;

    private final Handler ui = new Handler();
    private final View[] thinkingDots = new View[3];
    private Runnable dotsRun;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = Store.get(this);
        cfg = AiConfig.load(this);
        density = getResources().getDisplayMetrics().density;
        setContentView(build());
        restoreDraft();
        greet();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 用户可能刚进设置换了模型，回到这里要拿最新的
        cfg = AiConfig.load(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 没发出去的内容留在本机，下次进来还在
        String t = input == null ? "" : input.getText().toString();
        getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putString("draft", t).apply();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopDots();
    }

    private int dp(float v) { return Math.round(v * density); }

    private int c(int id) { return getResources().getColor(id); }

    // ---------------- UI ----------------
    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.window_bg));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(12), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setContentDescription("返回");
        back.setBackground(round(c(R.color.segment_bg), dp(20)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        Press.attach(back);

        TextView title = new TextView(this);
        title.setText("AI 添加日程");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(c(R.color.text_primary));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(8);
        title.setLayoutParams(tlp);

        TextView setting = new TextView(this);
        setting.setText("设置");
        setting.setTextSize(13);
        setting.setTextColor(Theme.brand(this));
        setting.setPadding(dp(14), dp(10), dp(14), dp(10));
        setting.setBackground(round(c(R.color.segment_bg), dp(14)));
        setting.setContentDescription("AI 接口设置");
        setting.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
        Press.attach(setting);

        bar.addView(back);
        bar.addView(title);
        bar.addView(setting);
        root.addView(bar);

        scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bubbles = new LinearLayout(this);
        bubbles.setOrientation(LinearLayout.VERTICAL);
        bubbles.setPadding(dp(16), dp(8), dp(16), dp(16));
        scroll.addView(bubbles);
        root.addView(scroll);

        // 底部：附件条 + 输入行
        bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(12), dp(6), dp(12), dp(12));
        bottom.setBackgroundColor(c(R.color.window_bg));

        attachBar = new LinearLayout(this);
        attachBar.setOrientation(LinearLayout.HORIZONTAL);
        attachBar.setGravity(Gravity.CENTER_VERTICAL);
        attachBar.setVisibility(View.GONE);
        attachBar.setPadding(0, 0, 0, dp(8));

        attachThumb = new ImageView(this);
        attachThumb.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        attachThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        attachThumb.setClipToOutline(true);
        attachThumb.setOutlineProvider(new ViewOutlineProvider() {
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10));
            }
        });

        attachInfo = new TextView(this);
        attachInfo.setTextSize(12);
        attachInfo.setTextColor(c(R.color.text_secondary));
        attachInfo.setLineSpacing(dp(2), 1f);
        attachInfo.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams aip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        aip.leftMargin = dp(10);
        aip.rightMargin = dp(6);
        attachInfo.setLayoutParams(aip);

        ImageView clear = new ImageView(this);
        clear.setImageResource(R.drawable.ic_close);
        clear.setColorFilter(c(R.color.text_secondary));
        clear.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        clear.setScaleType(ImageView.ScaleType.CENTER);
        clear.setContentDescription("移除图片");
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setPending(null, null); }
        });
        Press.attach(clear);

        attachBar.addView(attachThumb);
        attachBar.addView(attachInfo);
        attachBar.addView(clear);
        bottom.addView(attachBar);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.BOTTOM);

        pick = new ImageView(this);
        pick.setImageResource(R.drawable.ic_image);
        pick.setColorFilter(c(R.color.text_secondary));
        pick.setBackground(round(c(R.color.segment_bg), dp(12)));
        pick.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        pick.setScaleType(ImageView.ScaleType.CENTER);
        pick.setContentDescription("添加图片");
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickImage(); }
        });
        Press.attach(pick);

        input = new EditText(this);
        input.setHint("说明天十点在三教 302 上课，提前 15 分钟提醒");
        input.setHintTextColor(c(R.color.text_tertiary));
        input.setTextColor(c(R.color.text_primary));
        input.setTextSize(14);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        input.setMinLines(1);
        input.setMaxLines(4);
        input.setBackgroundResource(R.drawable.bg_field);
        input.setPadding(dp(14), dp(11), dp(14), dp(11));
        input.setContentDescription("描述要添加的日程");
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(8);
        input.setLayoutParams(ilp);
        // 聚焦时给一圈主色描边，替代系统默认的难看光晕
        input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                input.setBackground(has ? fieldBgFocused() : getResources().getDrawable(R.drawable.bg_field));
            }
        });
        // 输入即校验：空内容时发送键不可用，不用点了没反应
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c2) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c2) { }
            public void afterTextChanged(Editable s) {
                if (!busy) applySendState();
            }
        });

        send = new TextView(this);
        send.setText("发送");
        send.setTextSize(14);
        send.setTypeface(Typeface.DEFAULT_BOLD);
        send.setGravity(Gravity.CENTER);
        send.setTextColor(0xFFFFFFFF);
        send.setBackgroundResource(R.drawable.bg_btn_brand);
        send.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Theme.brand(this)));
        send.setPadding(0, 0, 0, 0);
        // 固定宽度：忙时把文字换成「···」，按钮不能跟着变宽，否则整行跳动
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(64), dp(44));
        slp.leftMargin = dp(8);
        send.setLayoutParams(slp);
        send.setContentDescription("发送");
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSend(); }
        });
        Press.attach(send);

        inputRow.addView(pick);
        inputRow.addView(input);
        inputRow.addView(send);
        bottom.addView(inputRow);
        root.addView(bottom);

        applySendState();
        return root;
    }

    private Drawable fieldBgFocused() {
        GradientDrawable inner = new GradientDrawable();
        inner.setColor(c(R.color.chip_bg));
        inner.setCornerRadius(dp(12));
        inner.setStroke(dp(1), Theme.brand(this));

        GradientDrawable ring = new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setCornerRadius(dp(15));
        int bc = Theme.brand(this);
        ring.setStroke(dp(2), Color.argb(0x33, Color.red(bc), Color.green(bc), Color.blue(bc)));

        LayerDrawable ld = new LayerDrawable(new Drawable[]{ring, inner});
        ld.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        return ld;
    }

    private void openSettings() {
        startActivity(new Intent(this, AiSettingsActivity.class));
        overridePendingTransition(R.anim.activity_right_in, R.anim.activity_right_out);
    }

    // ---------------- 发送键状态 ----------------
    /** 有内容才亮，没内容置灰不可点；忙的时候统一锁住 */
    private void applySendState() {
        if (send == null) return;
        boolean has = false;
        if (input != null) has = input.getText().toString().trim().length() > 0;
        if (pendingImage != null) has = true;
        boolean on = has && !busy && !attaching;
        send.setEnabled(on);
        send.setAlpha(on ? 1f : 0.35f);
    }

    private void setBusy(boolean b) {
        busy = b;
        send.setText(b ? "···" : "发送");
        send.setEnabled(!b);
        send.setAlpha(b ? 0.55f : 1f);
        pick.setAlpha((b || attaching) ? 0.35f : 1f);
        if (!b) applySendState();
    }

    // ---------------- 图片 ----------------
    private void pickImage() {
        if (busy) {
            toast("等这条回复结束再加图片");
            return;
        }
        if (attaching) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "选择图片"), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_PICK) {
            super.onActivityResult(req, res, data);
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();

        attaching = true;
        pick.setAlpha(0.35f);
        TransitionManager.beginDelayedTransition(bottom);
        attachBar.setVisibility(View.VISIBLE);
        attachThumb.setBackground(round(c(R.color.segment_bg), dp(10)));
        attachThumb.setImageDrawable(null);
        attachInfo.setText("正在处理图片…");
        applySendState();

        new Thread(new Runnable() {
            public void run() {
                ImageUtil.Encoded enc = null;
                String err = null;
                try {
                    enc = ImageUtil.encode(AiChatActivity.this, uri);
                } catch (Exception ex) {
                    err = ex.getMessage();
                }
                final ImageUtil.Encoded fEnc = enc;
                final String fErr = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        if (fErr != null) {
                            attaching = false;
                            pick.setAlpha(1f);
                            TransitionManager.beginDelayedTransition(bottom);
                            attachBar.setVisibility(View.GONE);
                            applySendState();
                            bubbleSys("这张图处理不了：" + fErr + "。换一张试试。");
                            return;
                        }
                        setPending(fEnc.dataUrl, fEnc.thumb);
                        String model = cfg.model == null ? "" : cfg.model.trim();
                        bubbleSys("图片已就绪（" + fEnc.width + "×" + fEnc.height + "，"
                                + kb(fEnc.bytes) + "），当前模型 " + model
                                + " 需要支持识图才能读它。");
                    }
                });
            }
        }).start();
    }

    private void setPending(String dataUrl, Bitmap thumb) {
        pendingImage = dataUrl;
        pendingThumb = thumb;
        attaching = false;
        pick.setAlpha(busy ? 0.35f : 1f);
        TransitionManager.beginDelayedTransition(bottom);
        if (dataUrl == null) {
            attachBar.setVisibility(View.GONE);
            attachThumb.setImageDrawable(null);
            attachInfo.setText("");
            applySendState();
            return;
        }
        attachBar.setVisibility(View.VISIBLE);
        attachThumb.setImageBitmap(thumb);
        int bytes = Math.max(1, dataUrl.length() * 3 / 4);
        attachInfo.setText("图片已就绪 · " + kb(bytes) + "\n发送时和文字一起交给模型");
        applySendState();
    }

    private String kb(int bytes) {
        if (bytes < 1024) return bytes + " B";
        return (bytes / 1024) + " KB";
    }

    // ---------------- 草稿 ----------------
    private void restoreDraft() {
        String d = getSharedPreferences(PREF_UI, MODE_PRIVATE).getString("draft", "");
        if (d == null || d.trim().length() == 0) return;
        input.setText(d);
        input.setSelection(d.length());
        applySendState();
        toast("上次没发出去的文字已经放回输入框");
    }

    private void clearDraft() {
        getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().remove("draft").apply();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------------- 空状态 ----------------
    private void greet() {
        if (!cfg.ready()) {
            bubbleSys("还没配置 AI 接口。点右上角「设置」填接口地址、API Key 和模型名，然后就能用自然语言加日程了。");
            TextView go = new TextView(this);
            go.setText("去配置接口 →");
            go.setTextSize(13);
            go.setTypeface(Typeface.DEFAULT_BOLD);
            go.setTextColor(Theme.brand(this));
            go.setPadding(dp(4), dp(2), dp(4), dp(10));
            go.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openSettings(); }
            });
            Press.attach(go);
            bubbles.addView(go);
            return;
        }
        TextView tip = new TextView(this);
        tip.setText("说一句话，或者传一张截图，我来读成日程。");
        tip.setTextSize(13);
        tip.setTextColor(c(R.color.text_secondary));
        tip.setLineSpacing(dp(3), 1f);
        tip.setPadding(dp(4), dp(2), dp(4), dp(10));
        bubbles.addView(tip);

        // 不知道怎么说时，点一个示例就行
        String[] samples = {
                "明天上午十点在三教 302 上高数，提前 15 分钟提醒",
                "每周一三五早上八点跑步，一小时",
                "这周五下午三点组会，线上腾讯会议"
        };
        for (final String s : samples) {
            TextView chip = new TextView(this);
            chip.setText(s);
            chip.setTextSize(13);
            chip.setTextColor(c(R.color.text_primary));
            GradientDrawable g = new GradientDrawable();
            g.setColor(c(R.color.chip_bg));
            g.setCornerRadius(dp(12));
            g.setStroke(dp(1), c(R.color.divider));
            chip.setBackground(g);
            chip.setPadding(dp(12), dp(9), dp(12), dp(9));
            chip.setTextIsSelectable(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    input.setText(s);
                    input.setSelection(s.length());
                    input.requestFocus();
                    applySendState();
                }
            });
            Press.attach(chip);
            bubbles.addView(chip);
        }

        TextView picTip = new TextView(this);
        picTip.setText("也可以点左下角传课程表、会议邀请或通知截图。");
        picTip.setTextSize(12);
        picTip.setTextColor(c(R.color.text_tertiary));
        picTip.setPadding(dp(4), dp(6), dp(4), dp(4));
        bubbles.addView(picTip);
        scrollBottom();
    }

    // ---------------- 气泡 ----------------
    /** 新气泡淡入 + 轻微上移，避免一下子蹦出来 */
    private void enter(View v) {
        v.setAlpha(0f);
        v.setTranslationY(dp(8));
        v.animate().alpha(1f).translationY(0f).setDuration(Press.dur(v, 220))
                .setInterpolator(android.view.animation.AnimationUtils.loadInterpolator(
                        this, R.interpolator.activity_interp))
                .start();
    }

    private void bubbleUser(String text, Bitmap thumb) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setLayoutParams(margins(0, dp(6), 0, 0));
        wrap.setGravity(Gravity.END);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Theme.brand(this), dp(14)));
        box.setPadding(dp(7), dp(7), dp(7), dp(7));

        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.55f);
        if (thumb != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(thumb);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAdjustViewBounds(true);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10));
                }
            });
            iv.setLayoutParams(new LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(iv);
        }

        if (text != null && text.length() > 0) {
            TextView t = new TextView(this);
            t.setText(text);
            t.setTextSize(14);
            t.setTextColor(0xFFFFFFFF);
            t.setPadding(dp(7), dp(thumb == null ? 3 : 8), dp(7), dp(3));
            t.setTextIsSelectable(true);
            box.addView(t);
        }

        wrap.addView(box);
        bubbles.addView(wrap);
        enter(wrap);
        scrollBottom();
    }

    private TextView aiBubble(String text) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setLayoutParams(margins(0, dp(8), 0, 0));
        wrap.setGravity(Gravity.START);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(c(R.color.text_primary));
        GradientDrawable g = new GradientDrawable();
        g.setColor(c(R.color.surface));
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), c(R.color.divider));
        t.setBackground(g);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        t.setTextIsSelectable(true);
        wrap.addView(t);
        bubbles.addView(wrap);
        enter(wrap);
        scrollBottom();
        return t;
    }

    private void bubbleSys(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(c(R.color.text_secondary));
        t.setLineSpacing(dp(3), 1f);
        t.setPadding(dp(4), dp(6), dp(4), dp(6));
        bubbles.addView(t);
        enter(t);
        scrollBottom();
    }

    /** 等待回复时的三点呼吸，比一行「正在思考…」更像在干活 */
    private View bubbleThinking(String label) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setLayoutParams(margins(0, dp(8), 0, 0));
        wrap.setGravity(Gravity.START);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(c(R.color.surface));
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), c(R.color.divider));
        box.setBackground(g);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setTextColor(c(R.color.text_secondary));
        box.addView(t);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = dp(9);
        row.setLayoutParams(rlp);

        for (int i = 0; i < 3; i++) {
            View d = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(5), dp(5));
            dlp.rightMargin = i < 2 ? dp(4) : 0;
            d.setLayoutParams(dlp);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(Theme.brand(this));
            d.setBackground(dg);
            d.setAlpha(0.25f);
            row.addView(d);
            thinkingDots[i] = d;
        }
        box.addView(row);
        wrap.addView(box);
        bubbles.addView(wrap);
        enter(wrap);
        scrollBottom();
        startDots();
        return wrap;
    }

    private void startDots() {
        stopDots();
        dotsRun = new Runnable() {
            int step = 0;
            public void run() {
                for (int i = 0; i < 3; i++) {
                    float a = (i == step % 3) ? 1f : 0.25f;
                    View d = thinkingDots[i];
                    if (d != null) d.animate().alpha(a).setDuration(180).start();
                }
                step++;
                ui.postDelayed(this, 220);
            }
        };
        ui.post(dotsRun);
    }

    private void stopDots() {
        if (dotsRun != null) {
            ui.removeCallbacks(dotsRun);
            dotsRun = null;
        }
    }

    /** 出错时给原因 + 一个能点的重试，不让用户重新敲一遍 */
    private void bubbleError(String msg, boolean canRetry) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(c(R.color.surface));
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), c(R.color.divider));
        card.setBackground(g);
        card.setPadding(dp(14), dp(12), dp(14), dp(10));
        card.setLayoutParams(margins(0, dp(10), 0, dp(4)));

        TextView body = new TextView(this);
        body.setText(msg);
        body.setTextSize(13);
        body.setTextColor(c(R.color.text_primary));
        body.setLineSpacing(dp(3), 1f);
        body.setTextIsSelectable(true);
        card.addView(body);

        if (canRetry) {
            TextView retry = new TextView(this);
            retry.setText("重试");
            retry.setTextSize(13);
            retry.setTypeface(Typeface.DEFAULT_BOLD);
            retry.setTextColor(Theme.brand(this));
            retry.setPadding(dp(10), dp(10), dp(10), dp(10));
            retry.setBackground(round(c(R.color.segment_bg), dp(12)));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(8);
            retry.setLayoutParams(rlp);
            retry.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (busy) return;
                    // 上次的 user 消息还在历史里，先撤掉再重发，免得叠成两条
                    if (!history.isEmpty() && "user".equals(history.get(history.size() - 1).role)) {
                        history.remove(history.size() - 1);
                    }
                    suppressUserBubble = true;
                    doSend();
                }
            });
            Press.attach(retry);
            card.addView(retry);
        }

        bubbles.addView(card);
        enter(card);
        scrollBottom();
    }

    /** 模型不识图时的提示卡片：说清楚原因 + 给可点的换模型入口 */
    private void noVisionTip(AiClient.NoVisionException nv) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(c(R.color.surface));
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), 0x55E85F5F);
        card.setBackground(g);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setLayoutParams(margins(0, dp(10), 0, dp(4)));

        TextView head = new TextView(this);
        head.setText("这个模型读不了图片");
        head.setTextSize(14);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setTextColor(0xFFE85F5F);
        head.setPadding(0, 0, 0, dp(6));
        card.addView(head);

        TextView body = new TextView(this);
        body.setText("当前模型「" + nv.model + "」拒绝了图片内容，它只处理文字。\n\n"
                + "去右上角「设置」换成支持识图的模型，常用的几个：\n"
                + "· glm-4v-flash　智谱，免费\n"
                + "· qwen-vl-max　通义千问\n"
                + "· gpt-4o-mini　OpenAI\n"
                + "· moonshot-v1-8k-vision-preview　Kimi\n\n"
                + "图片和文字已经放回输入框，换好模型后直接点「发送」。");
        body.setTextSize(13);
        body.setTextColor(c(R.color.text_primary));
        body.setLineSpacing(dp(4), 1f);
        card.addView(body);

        TextView act = new TextView(this);
        act.setText("去 AI 设置 →");
        act.setTextSize(13);
        act.setTypeface(Typeface.DEFAULT_BOLD);
        act.setTextColor(Theme.brand(this));
        act.setPadding(dp(10), dp(10), dp(10), dp(10));
        act.setBackground(round(c(R.color.segment_bg), dp(12)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(10);
        act.setLayoutParams(alp);
        act.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
        Press.attach(act);
        card.addView(act);

        bubbles.addView(card);
        enter(card);
        scrollBottom();
    }

    private void scrollBottom() {
        scroll.post(new Runnable() {
            public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
        });
    }

    // ---------------- 发送 ----------------
    private void doSend() {
        if (busy) return;
        if (attaching) {
            toast("图片还在处理，稍等一下");
            return;
        }
        final String text = input.getText().toString().trim();
        final String img = pendingImage;
        if (text.length() == 0 && img == null) return;
        if (!cfg.ready()) {
            bubbleSys("先点右上角「设置」配置 AI 接口。");
            return;
        }
        final Bitmap thumb = pendingThumb;

        input.setText("");
        clearDraft();
        setPending(null, null);
        if (!suppressUserBubble) {
            bubbleUser(text.length() == 0 ? "（看这张图）" : text, img != null ? thumb : null);
        }
        suppressUserBubble = false;

        history.add(new AiClient.Msg("user", text, img));
        trimHistory();

        setBusy(true);
        final View thinking = bubbleThinking(img != null ? "正在看图" : "正在思考");

        new Thread(new Runnable() {
            public void run() {
                String reply = null;
                String err = null;
                AiClient.NoVisionException nv = null;
                try {
                    reply = AiClient.chat(cfg, systemPrompt(img != null), history);
                } catch (AiClient.NoVisionException ex) {
                    nv = ex;
                } catch (Exception ex) {
                    err = ex.getMessage();
                }
                final String fReply = reply;
                final String fErr = err;
                final AiClient.NoVisionException fNv = nv;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        stopDots();
                        bubbles.removeView(thinking);
                        setBusy(false);

                        if (fNv != null) {
                            // 把这条带图消息撤掉，免得换模型后重发变成两条
                            if (!history.isEmpty()) history.remove(history.size() - 1);
                            if (img != null) setPending(img, thumb);
                            if (text.length() > 0 && input.getText().length() == 0) input.setText(text);
                            noVisionTip(fNv);
                            return;
                        }
                        if (fErr != null) {
                            // 内容和图片都放回去，重试按钮一点就重发
                            if (img != null) setPending(img, thumb);
                            if (text.length() > 0 && input.getText().length() == 0) input.setText(text);
                            history.remove(history.size() - 1);
                            bubbleError("没发出去：" + fErr, true);
                            return;
                        }
                        history.add(new AiClient.Msg("assistant", fReply));
                        trimHistory();
                        AiParser.Result r = AiParser.parse(fReply, store);
                        String say = r.reply == null || r.reply.length() == 0 ? "我已理解你的安排。" : r.reply;
                        aiBubble(say);
                        if (r.error.length() > 0) {
                            bubbleSys(r.error);
                        }
                        if (!r.events.isEmpty()) {
                            showPreview(r.events);
                        }
                    }
                });
            }
        }).start();
    }

    private void trimHistory() {
        while (history.size() > 10) history.remove(0);
    }

    private void showPreview(final List<Event> events) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setLayoutParams(margins(0, dp(10), 0, dp(4)));

        TextView head = new TextView(this);
        head.setText("识别到 " + events.size() + " 条日程");
        head.setTextSize(13);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setTextColor(c(R.color.text_primary));
        head.setPadding(0, 0, 0, dp(8));
        card.addView(head);

        for (Event e : events) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));

            View dot = new View(this);
            dot.setLayoutParams(new LinearLayout.LayoutParams(dp(8), dp(8)));
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            gd.setColor(store.colorOf(e));
            dot.setBackground(gd);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(10);
            col.setLayoutParams(clp);

            TextView t1 = new TextView(this);
            t1.setText(e.title);
            t1.setTextSize(14);
            t1.setTextColor(c(R.color.text_primary));

            TextView t2 = new TextView(this);
            t2.setText(fmtWhen(e));
            t2.setTextSize(12);
            t2.setTextColor(c(R.color.text_secondary));
            t2.setFontFeatureSettings("tnum");

            col.addView(t1);
            col.addView(t2);

            row.addView(dot);
            row.addView(col);
            card.addView(row);
        }

        final TextView add = new TextView(this);
        add.setText("添加到日程");
        add.setTextSize(14);
        add.setTypeface(Typeface.DEFAULT_BOLD);
        add.setGravity(Gravity.CENTER);
        add.setTextColor(0xFFFFFFFF);
        add.setBackgroundResource(R.drawable.bg_btn_brand);
        add.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Theme.brand(this)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        alp.topMargin = dp(10);
        add.setLayoutParams(alp);

        // 加完之后换成结果摘要 + 下一步，而不是只把按钮变灰晾在那儿
        final TextView resultLine = new TextView(this);
        resultLine.setTextSize(13);
        resultLine.setTextColor(c(R.color.text_secondary));
        resultLine.setPadding(0, dp(10), 0, 0);
        resultLine.setVisibility(View.GONE);
        resultLine.setFontFeatureSettings("tnum");

        final LinearLayout doneRow = new LinearLayout(this);
        doneRow.setOrientation(LinearLayout.HORIZONTAL);
        doneRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams drp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drp.topMargin = dp(10);
        doneRow.setLayoutParams(drp);

        TextView goCal = new TextView(this);
        goCal.setText("查看日程");
        goCal.setTextSize(12);
        goCal.setTypeface(Typeface.DEFAULT_BOLD);
        goCal.setGravity(Gravity.CENTER);
        goCal.setTextColor(0xFFFFFFFF);
        goCal.setBackground(round(Theme.brand(this), dp(12)));
        goCal.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1f));
        goCal.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        Press.attach(goCal);

        TextView again = new TextView(this);
        again.setText("继续添加");
        again.setTextSize(12);
        again.setGravity(Gravity.CENTER);
        again.setTextColor(c(R.color.text_primary));
        again.setBackground(round(c(R.color.segment_bg), dp(12)));
        LinearLayout.LayoutParams agp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        agp.leftMargin = dp(8);
        again.setLayoutParams(agp);
        again.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                input.requestFocus();
                input.postDelayed(new Runnable() {
                    public void run() {
                        android.view.inputmethod.InputMethodManager im =
                                (android.view.inputmethod.InputMethodManager)
                                        getSystemService(INPUT_METHOD_SERVICE);
                        if (im != null) im.showSoftInput(input, 0);
                    }
                }, 120);
            }
        });
        Press.attach(again);

        TextView undo = new TextView(this);
        undo.setText("撤销");
        undo.setTextSize(12);
        undo.setGravity(Gravity.CENTER);
        undo.setTextColor(c(R.color.text_primary));
        undo.setBackground(round(c(R.color.segment_bg), dp(12)));
        LinearLayout.LayoutParams ugp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        ugp.leftMargin = dp(8);
        undo.setLayoutParams(ugp);
        undo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (Event e : events) store.remove(e.id);
                TransitionManager.beginDelayedTransition((ViewGroup) card.getParent());
                doneRow.setVisibility(View.GONE);
                resultLine.setVisibility(View.GONE);
                add.setVisibility(View.VISIBLE);
                toast("已撤销，这几条日程已删掉");
                scrollBottom();
            }
        });
        Press.attach(undo);

        doneRow.addView(goCal);
        doneRow.addView(again);
        doneRow.addView(undo);

        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (Event e : events) store.add(e);
                TransitionManager.beginDelayedTransition((ViewGroup) card.getParent());
                add.setVisibility(View.GONE);
                resultLine.setText("已添加 " + events.size() + " 条日程");
                resultLine.setVisibility(View.VISIBLE);
                doneRow.setVisibility(View.VISIBLE);
                toast("已添加 " + events.size() + " 条日程");
                scrollBottom();
            }
        });
        Press.attach(add);

        card.addView(add);
        card.addView(resultLine);
        card.addView(doneRow);
        bubbles.addView(card);
        enter(card);
        scrollBottom();
    }

    private String fmtWhen(Event e) {
        SimpleDateFormat md = new SimpleDateFormat("M月d日", Locale.getDefault());
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
        if (e.allDay) return md.format(new Date(e.start)) + " · 全天";
        String s = md.format(new Date(e.start)) + " " + hm.format(new Date(e.start)) + "–" + hm.format(new Date(e.end));
        if (e.remind >= 0) s += e.remind == 0 ? " · 准时提醒" : " · 提前" + e.remind + "分钟";
        if ("weekly".equals(e.repeat)) s += " · 每周";
        else if ("daily".equals(e.repeat)) s += " · 每天";
        else if ("monthly".equals(e.repeat)) s += " · 每月";
        else if ("dates".equals(e.repeat)) s += " · 共 " + e.dates.size() + " 天";
        return s;
    }

    // ---------------- 提示词 ----------------
    private String systemPrompt(boolean withImage) {
        Calendar now = Calendar.getInstance();
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat wf = new SimpleDateFormat("EEEE", Locale.CHINA);
        StringBuilder cats = new StringBuilder();
        for (int i = 0; i < store.cats.size(); i++) {
            if (i > 0) cats.append("、");
            cats.append(store.cats.get(i).name);
        }
        String base = "你是手机日程助手的解析器。把用户的话变成日程，只输出一个 JSON 对象，不要解释、不要代码块标记。\n"
                + "今天：" + df.format(now.getTime()) + " " + wf.format(now.getTime())
                + "，当前时间 " + new SimpleDateFormat("HH:mm", Locale.US).format(now.getTime()) + "。\n"
                + "输出结构：\n"
                + "{\"reply\":\"一句话自然回应\",\"events\":[{\"title\":\"\",\"date\":\"YYYY-MM-DD\",\"start\":\"HH:MM\","
                + "\"end\":\"HH:MM\",\"allDay\":false,\"location\":\"\",\"note\":\"\",\"repeat\":\"none\","
                + "\"dates\":[],\"category\":\"\",\"remind\":-1}]}\n"
                + "规则：\n"
                + "1. 相对日期必须换算成具体日期（明天、下周三、这周五都能算）。\n"
                + "2. 没给结束时间默认 1 小时；说「全天」「一整天」时 allDay=true，start/end 留空字符串。\n"
                + "3. repeat 只能是 none/daily/weekly/monthly/dates；说出多个具体日期时用 dates 并填 dates 数组（YYYY-MM-DD）。\n"
                + "4. category 从这些里挑最合适的一个：" + cats + "；都不合适就留空。\n"
                + "5. 用户只是在聊天、没有新增安排时，events 返回空数组 []。\n"
                + "6. 用户要求修改刚才的日程时，输出修改后的完整 events。\n"
                + "7. remind 是提前多少分钟提醒：说「提前15分钟」就填 15，说「准时提醒」填 0，没提就不填或填 -1。";
        if (!withImage) return base;
        return base
                + "\n8. 这次用户附带了一张图片。先仔细读图：可能是课程表、会议邀请、聊天记录、通知截图或手写便条。"
                + "把图里所有能成为日程的事项都提取出来，一条一个 event，按上面格式输出。\n"
                + "9. 图片里没写年份时按今天所在年份推断；只有星期没有具体日期的，换算成最近的那一天。"
                + "同一天同一门课的重复安排（如第 1-16 周每周三），用 repeat=weekly 加 dates 数组列出全部上课日期。\n"
                + "10. 图里的内容完全认不出来时，在 reply 里说明看到的是什么，events 返回 []。";
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = l;
        lp.topMargin = t;
        lp.rightMargin = r;
        lp.bottomMargin = b;
        return lp;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_BACK && !busy) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.activity_back_in, R.anim.activity_back_out);
    }
}
