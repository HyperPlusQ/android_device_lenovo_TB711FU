package com.lenovo.ledcontrol;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;

import androidx.preference.PreferenceViewHolder;
import androidx.preference.SwitchPreferenceCompat;

/**
 * 触发器行专用开关偏好：**行点击只打开编辑弹窗**，开关本体点击只切换启用状态。
 *
 * <p>背景一（行点击）：AndroidX {@code TwoStatePreference.performClick()} 会先执行
 * {@code onClick()}（默认 {@code callChangeListener(!checked)} → 切换开关并回调
 * {@code OnPreferenceChangeListener}），之后才回调 {@code OnPreferenceClickListener}。
 * 若沿用 {@link SwitchPreferenceCompat}，点触发器行会「先切换启用、再弹编辑框」。
 * 因此这里重写 {@code onClick()} 为空：行点击只走 {@code OnPreferenceClickListener} 打开编辑弹窗。
 *
 * <p>背景二（开关点击）：SettingsLib Expressive 的行布局
 * （{@code settingslib_expressive_preference_switch.xml}）用的是 {@code MaterialSwitch}
 * + {@code ?expressiveSwitchStyle}，该样式默认 {@code clickable=false}——原生 Settings 的
 * 语义是「整行都是开关的点击目标」。但本页需要「点行=编辑、点开关=切换」，所以要在
 * {@link #onBindViewHolder} 里把行内的 {@link CompoundButton} 重新设为可点击，并**接管**它的点击：
 * 清掉 {@code SwitchPreferenceCompat} 自己挂的 {@code OnCheckedChangeListener}，改挂
 * {@code OnClickListener}；若监听器返回 false（例如「应用状态」触发器尚未选应用）则把开关外观恢复为未选中。
 *
 * <p>背景三（首击失效，v5 真机定位，build 5→6）：真机发现「每个开关第一次点击不生效、第二次才生效」。
 * 逐帧 dump（{@code uiautomator}）证据：首击前焦点在第一个触发器开关上（RecyclerView 初始焦点），
 * 点击某个开关后 **焦点转移到该开关、但未发生 toggle / 回调**；已聚焦的开关再点即正常。
 * 根因是这里曾设置 {@code setFocusableInTouchMode(true)}：触摸模式下 focusableInTouchMode 的控件
 * 第一次点按只用于「取焦点」，事件被消费而不会触发 click；同时它让 RecyclerView 在进入页面时把
 * 初始焦点落到第一个开关上（真机 dump：{@code focused="true"} 在开关上）。修复：只保留
 * {@code clickable/focusable}，**显式关闭 {@code focusableInTouchMode}**（与普通 Button/CheckBox 一致），
 * 触屏点按直接触发 click；键盘/方向键仍可聚焦开关并回车切换。
 *
 * <p>此外 {@link CompoundButton#performClick()} 是**先 {@code toggle()}（视图已翻转）再回调
 * {@code OnClickListener}**；若同次点击里 AndroidX 原生 {@code OnCheckedChangeListener} 也生效，
 * 偏好状态可能已被它更新。因此点击目标值取视图翻转后的 {@code switchView.isChecked()}：
 * 若已等于偏好状态（原生 listener 已处理）则直接返回（幂等）；否则走
 * {@code callChangeListener → setChecked}，失败则回弹外观。单/双回调路径都只切一次。
 *
 * <p>{@code MainSwitchPreference}（总开关）不继承此类：它直接绑定 SettingsLib 的
 * MainSwitchBar（与系统设置/DolbySettings 同一实现），行为与原生一致。
 */
public class LedSwitchPreference extends SwitchPreferenceCompat {

    public LedSwitchPreference(Context context, AttributeSet attrs, int defStyleAttr,
            int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public LedSwitchPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public LedSwitchPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public LedSwitchPreference(Context context) {
        super(context);
    }

    /** 行点击：no-op。不调用 callChangeListener / setChecked，编辑弹窗由 OnPreferenceClickListener 打开。 */
    @Override
    protected void onClick() {
        // 开关本体的切换由 onBindViewHolder 里挂到开关上的 OnClickListener 独立处理。
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final CompoundButton switchView = findCompoundButton(holder.itemView);
        if (switchView == null) {
            return;
        }
        // 行内的 MaterialSwitch 默认 clickable=false（整行才是点击目标）；这里让开关本体可点击。
        // 关键：不要开 focusableInTouchMode——触摸模式下 fitMode 控件第一次点按只取焦点、不触发 click
        // （build 5 真机首击失效根因），且会让 RecyclerView 把初始焦点落到第一个开关上。
        switchView.setClickable(true);
        switchView.setFocusable(true);
        switchView.setFocusableInTouchMode(false);
        // 接管点击：不让 SwitchPreferenceCompat 自带的 OnCheckedChangeListener 与自定义监听双触发。
        switchView.setOnCheckedChangeListener(null);
        switchView.setOnClickListener(v -> {
            // CompoundButton.performClick() 先 toggle() 再回调这里：视图此时已是「点击后的目标态」。
            // target == isChecked() 说明原生 OnCheckedChangeListener 已在本次点击中处理过
            // （callChangeListener → onTriggerToggled → refreshUi 已更新偏好），直接返回，避免双回调。
            final boolean target = switchView.isChecked();
            if (target == isChecked()) {
                return;
            }
            if (callChangeListener(target)) {
                setChecked(target);
            } else {
                // 监听器拒绝（如应用状态触发器取消选应用）：恢复开关外观，由调用方决定后续 UI。
                switchView.setChecked(isChecked());
            }
        });
    }

    /** 在行视图中递归查找唯一的 CompoundButton（SettingsLib Expressive 行内即 MaterialSwitch）。 */
    private static CompoundButton findCompoundButton(View view) {
        if (view instanceof CompoundButton) {
            return (CompoundButton) view;
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                final CompoundButton found = findCompoundButton(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
