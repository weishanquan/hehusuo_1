package com.steamaple.greenbirdkidslock;

import android.annotation.SuppressLint;
import android.os.Bundle;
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

        // 开启 JS 支持
        webView.getSettings().setJavaScriptEnabled(true);
        
        // 确保网页内的链接在 WebView 内部跳转，而不是弹到外部浏览器
        webView.setWebViewClient(new WebViewClient());

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url != null) {
            webView.loadUrl(url);
        }

        // 修复关闭按钮：点击后平滑退出，回到主界面
        ivClose.setOnClickListener(v -> finish());
    }

    // 👇【核心修复】拦截物理返回键和全面屏手势返回
    @Override
    public void onBackPressed() {
        // 如果网页还能后退，就让它后退
        if (webView != null && webView.canGoBack()) {
            webView.goBack(); 
        } else {
            // 网页退到底了，直接销毁当前页面
            finish();
        }
    }

    // 安全释放 WebView 内存，防止内存泄漏导致底层白屏
    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.loadDataWithBaseURL(null, "", "text/html", "utf-8", null);
            webView.clearHistory();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
