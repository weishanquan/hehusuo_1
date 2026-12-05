package com.steamaple.greenbirdkidslock;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import androidx.appcompat.app.AppCompatActivity;

public class WebActivity extends AppCompatActivity {

    public static final String EXTRA_URL = "extra_url";
    private WebView webView;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_web);

        webView = findViewById(R.id.webView);
        ImageView ivClose = findViewById(R.id.ivClose);

        webView.getSettings().setJavaScriptEnabled(true);
        
        // 确保网页内的链接在 WebView 内部跳转，而不是弹到浏览器
        webView.setWebViewClient(new WebViewClient());

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null) {
            webView.loadUrl(url);
        }

        // 修复关闭按钮：点击后平滑退出，回到主界面
        ivClose.setOnClickListener(v -> finish());
    }

    // 拦截物理返回键和手势返回，优先让网页后退
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && webView.canGoBack()) {
            webView.goBack(); // 网页可以后退就后退
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
