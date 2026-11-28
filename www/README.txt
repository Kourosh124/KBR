ساختار واقعی پوشه‌ی وب برنامه‌ی Rechnung
========================================

www/
├── index.html                 فایل اصلی برنامه
├── icon.png                   منبع آیکون برنامه اندروید
├── rechnung-folder-bridge.js  پل File System Access API به Android SAF
├── lib/
│   └── jsafa-pdf.umd.js       کتابخانه‌ی PDF (بارگذاری‌شده از index.html)
└── Fonts/
    ├── Vazirmatn-Regular.js
    ├── Vazirmatn-Regular.ttf
    ├── Vazirmatn-Bold.js
    └── Vazirmatn-Bold.ttf

نکات:
1. در APK، برنامه از طریق WebView و فایل‌های محلی Capacitor اجرا می‌شود؛ اجرای مستقیم با file:// برای توسعه‌ی وب مستقل توصیه نمی‌شود.
2. نام و مسیر فعلی کتابخانه PDF دقیقاً lib/jsafa-pdf.umd.js است؛ نیازی به تغییر نام نیست.
3. فونت‌های JS برای جاسازی در PDF و فایل‌های TTF برای استفاده‌ی مستقیم/مرجع نگهداری می‌شوند.
4. آیکون launcher اندروید از icon.png تولید می‌شود؛ ساخت APK این مرحله را خودکار انجام می‌دهد.
5. پوشه‌ی خروجی PDF به‌صورت پویا در فضای ذخیره‌سازی انتخاب‌شده توسط کاربر ساخته می‌شود و بخشی از این مخزن نیست.
