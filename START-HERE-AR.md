# PrivaGPT · حزمة السورس للمراجعة الأخيرة

هذه حزمة المشروع الفعلية لأسترا وكاربون. ابدأ من `AGENTS.md` و`docs/plan/PLAN.md`. تشمل تطبيق Kotlin وCompose في `app/`، وكود خادم الإشارة للاتصال داخل التطبيق في `server/`، وأدوات البناء والاختبارات والتوثيق. الاختبارات والملفات الاصطناعية الصغيرة هنا لإثبات السلوك، وليست مشروعات تجريبية منفصلة.

## ابدأ المراجعة من هنا
1. [الإعدادات وأول تشغيل](docs/plan/settings-and-first-launch-ar.md): من التثبيت النظيف إلى حفظ الخيارات، ومن الترقية إلى الإعدادات دون إعادة الترحيب.
2. [العناوين ونتائج ملفاتي](docs/plan/readable-headings-ar.md): عنوان كامل في الشاشات الضيقة، وفقرات مطابقة دون قص، واقتباسات الذكاء مفصولة عن سياق المصدر.
3. [الأيقونات](docs/plan/feature-icons-ar.md): مراجعة الاتساق والدلالة على الأداة بالعربية والإنجليزية.
4. [تسليم التعديلات السابقة](docs/plan/dec17-assistant-handoff-ar.md) و[التحقق](docs/plan/release-validation.md): افصل نتائج كل نسخة عن نتائج النسخ الأقدم. من النقاط المفتوحة على الهاتف: تأخير ترجمة الميكروفون، حدود صلاحيات Honor، لوحة المفاتيح، واختبارات التثبيت والترقية. لا تعتبر أيًا منها مجتازًا لمجرد نجاح البناء.

## أمر التحقق أولًا
يتطلّب JDK 17 وAndroid SDK 36. في Windows استبدل `./gradlew` بـ `.\gradlew.bat`.
```powershell
.\gradlew.bat --no-daemon -PprivaStandalone=true -PprivaOfflineOcr=true :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest
python docs/plan/checks/check_source_encoding.py
python docs/plan/checks/check_room_migrations.py
python docs/plan/checks/check_ranked_fts.py
python docs/plan/checks/check_chat_placeholder.py
```
آخر نتيجة تحقق على السورس بعد إتمام `WO-01`..`WO-06c` (سورس فقط، دون بناء APK جديد): **572/572 اختبار وحدة (157 حزمة، 0 أخطاء أو تخطّي)** ونجاح `:app:lintDebug` واجتياز سكربتات التحقق الأربعة بالكامل.

## حقائق المنصة والتصميم الموثّقة
- استدلال GGUF المدمج يعمل على **المعالج المركزي فقط (`gpuLayers = 0`)** لضمان الاستقرار عبر الأجهزة.
- استخراج نصوص PDF والـ OCR الاختياري للـ PDF الممسوح ضوئيًا يتطلبان **Android 15+ (`API 35`)**؛ على أجهزة Android 14 (مثل Infinix Smart 9) تعمل ملفات TXT/MD/CSV/JSON/DOCX بينما يُعطَّل استيراد PDF.
- قاعدة بيانات Room على الإصدار **`v6`** (فهرس FTS4 بـ `unicode61` مع تطبيع عربي في `searchContent`)، مع محاذاة **16 KiB** للمكتبات الأصلية `.so` (`useLegacyPackaging = false`) في حزمتي المعاينة والإصدار، وحماية `SuperToolActivity` برمز تحقق داخلي لكل تثبيت.
- الاتصال الصوتي داخل التطبيق (`InAppCallActivity`) يُحجب بالكامل عند تفعيل الوضع المحلي فقط؛ وعند السماح تعمل اتصالات إشارة WebRTC وSTUN/TURN داخل WebView الأمامي وليس عبر سجل OkHttp لكل طلب في `PrivacyCenter`. الشاشات الثانوية للأدوات مؤجّلة كما في `docs/work_orders/MASTER_PLAN.md`.

## حدود التسليم
- لا APK، ولا مفاتيح API أو توقيع، ولا أوزان نماذج أو ملفات شخصية أو نواتج بناء.
- لا تغيير لمعرّفات الحزم أو رقم الإصدار أو توقيع المعاينة بغرض هذه المراجعة. لا إصدار ولا توزيع من دون موافقة صريحة جديدة من محمود.
- لا بديل سحابي تلقائي لطلب محلي فاشل، ولا تغيير للأذونات أو نطاق المستندات للمساعدة في الاختبار.
- دوّن كل تغيير في وثيقة العمل المتخصصة و`docs/plan/release-validation.md`. اذكر أمر التحقق الفعلي وما لا يزال يحتاج اختبارًا على Honor.
