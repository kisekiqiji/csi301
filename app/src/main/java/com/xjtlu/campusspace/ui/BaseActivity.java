package com.xjtlu.campusspace.ui;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

import com.xjtlu.campusspace.i18n.AppLanguage;

/**
 * 所有界面的基类：在 inflate 任何布局之前，先把用户选择的语言应用到 context 上。
 * 语言切换后调用 {@code recreate()} 即可让整个界面换成另一种语言。
 */
public abstract class BaseActivity extends AppCompatActivity {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }
}
