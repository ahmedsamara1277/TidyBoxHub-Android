# TidyBoxHub — تثبيت من GitHub بدون Android Studio

التطبيق يُبنى على GitHub ثم تحمّل ملف `apk` وتثبّته على الهاتف.

## 1) أنشئ مستودعاً عاماً

1. افتح [github.com/new](https://github.com/new)
2. الاسم: `TidyBoxHub-Android`
3. اختر **Public**
4. لا تضف README ولا .gitignore
5. Create repository

## 2) ارفع ملفات المشروع

من صفحة المستودع الفارغ: **uploading an existing file**

ارفع **كل** محتويات مجلد `TidyBoxHub-Android` بعد فك الضغط، بما فيها المجلد المخفي `.github`.

إذا لم يظهر `.github` بعد الرفع:

1. Add file → Create new file
2. الاسم بالضبط: `.github/workflows/build-apk.yml`
3. الصق محتوى الملف نفسه الموجود داخل المشروع
4. Commit

## 3) حمّل ملف التثبيت

1. تبويب **Actions**
2. افتح تشغيل **Build APK** (يبدأ وحده بعد الرفع، أو Run workflow)
3. انتظر حتى يصبح أخضر
4. أسفل الصفحة في **Artifacts** حمّل **TidyBoxHub**
5. فك الضغط عن الملف المضغوط. الناتج: `app-debug.apk`

## 4) ثبّته على الهاتف

انقل `app-debug.apk` إلى الهاتف (واتساب أو Google Drive أو كابل) وافتحه.

إن رفض الهاتف: الإعدادات ← الأمان ← السماح بالتثبيت من هذا التطبيق (الملفات أو Chrome).

الهاتف: أندرويد 8 أو أحدث.

أول استخدام: أضف مجلداً، واترك Dry-Run مفعّلاً حتى تتأكد قبل أي حذف.
