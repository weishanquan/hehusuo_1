    private void setupIconRecovery() {
        Button btnHideIcon = findViewById(R.id.btnHideIcon);
        LinearLayout llRecoveryMethods = findViewById(R.id.llRecoveryMethods);
        Button btnAddTile = findViewById(R.id.btnAddTile);
        Button btnEnableFloat = findViewById(R.id.btnEnableFloat);
        Button btnCopyScheme = findViewById(R.id.btnCopyScheme);
        Button btnOpenAppInfo = findViewById(R.id.btnOpenAppInfo);
        ImageView ivRecoveryQr = findViewById(R.id.ivRecoveryQr);

        if (btnHideIcon != null) {
            btnHideIcon.setOnClickListener(v -> {
                hideLauncherIcon();

                if (llRecoveryMethods != null) {
                    llRecoveryMethods.setVisibility(View.VISIBLE);
                }

                generateRecoveryQrCode(ivRecoveryQr);
            });
        }

        if (btnAddTile != null) {
            btnAddTile.setOnClickListener(v -> {
                try {
                    RecoveryTileService.requestListeningState(
                            this,
                            new ComponentName(this, RecoveryTileService.class)
                    );
                } catch (Exception e) {
                    Log.w(TAG, "磁贴刷新失败", e);
                }

                toast("请下拉通知栏，在编辑磁贴中添加“呵护锁”");
            });
        }

        if (btnEnableFloat != null) {
            btnEnableFloat.setOnClickListener(v -> {
                if (Settings.canDrawOverlays(this)) {
                    startRecoveryFloatService();
                    toast("悬浮小浮标已开启");
                } else {
                    Intent intent = new Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())
                    );
                    startActivity(intent);
                }
            });
        }

        if (btnCopyScheme != null) {
            btnCopyScheme.setOnClickListener(v -> {
                ClipboardManager cm =
                        (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

                ClipData clip = ClipData.newPlainText(
                        "recovery_scheme",
                        "hehusuo://open/parent_setting"
                );
                cm.setPrimaryClip(clip);

                toast("恢复链接已复制");
            });
        }

        if (btnOpenAppInfo != null) {
            btnOpenAppInfo.setOnClickListener(v -> {
                Intent intent = new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())
                );
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            });
        }
    }

    private void hideLauncherIcon() {
        try {
            ComponentName alias = new ComponentName(
                    this,
                    getPackageName() + ".LauncherAlias"
            );

            getPackageManager().setComponentEnabledSetting(
                    alias,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
            );

            toast("桌面图标已隐藏");
        } catch (Exception e) {
            Log.e(TAG, "隐藏桌面图标失败", e);
            toast("隐藏失败：" + e.getMessage());
        }
    }

    private void startRecoveryFloatService() {
        Intent serviceIntent = new Intent(this, RecoveryFloatService.class);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private void generateRecoveryQrCode(ImageView imageView) {
        if (imageView == null) {
            return;
        }

        String content = "hehusuo://open/parent_setting";

        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);

            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(
                    content,
                    BarcodeFormat.QR_CODE,
                    500,
                    500,
                    hints
            );

            Bitmap bitmap = Bitmap.createBitmap(
                    matrix.getWidth(),
                    matrix.getHeight(),
                    Bitmap.Config.RGB_565
            );

            for (int x = 0; x < matrix.getWidth(); x++) {
                for (int y = 0; y < matrix.getHeight(); y++) {
                    bitmap.setPixel(
                            x,
                            y,
                            matrix.get(x, y) ? Color.BLACK : Color.WHITE
                    );
                }
            }

            imageView.setImageBitmap(bitmap);
        } catch (WriterException e) {
            Log.e(TAG, "二维码生成失败", e);
            toast("二维码生成失败：" + e.getMessage());
        }
    }

    private void handleRecoveryUri(Intent intent) {
        if (intent == null || intent.getData() == null) {
            return;
        }

        Uri data = intent.getData();
        String scheme = data.getScheme();
        String host = data.getHost();
        String path = data.getPath();

        if (!"hehusuo".equals(scheme) || !"open".equals(host)) {
            return;
        }

        if (path == null || !path.startsWith("/parent_setting")) {
            return;
        }

        if (!launchedGate) {
            return;
        }

        runOnUiThread(this::showSettingsTab);
    }

    private void showSettingsTab() {
        View layoutHome = findViewById(R.id.layoutHomeContainer);
        View layoutSettings = findViewById(R.id.layoutSettingsContainer);
        View layoutStats = findViewById(R.id.layoutStatsContainer);
        View layoutMine = findViewById(R.id.layoutMineContainer);
        TextView navSettings = findViewById(R.id.navSettings);

        if (layoutHome != null) layoutHome.setVisibility(View.GONE);
        if (layoutSettings != null) layoutSettings.setVisibility(View.VISIBLE);
        if (layoutStats != null) layoutStats.setVisibility(View.GONE);
        if (layoutMine != null) layoutMine.setVisibility(View.GONE);

        if (navSettings != null) {
            updateNavTextColor(navSettings);
        }
    }
