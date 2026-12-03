# عميل iOS المشترك (Swift Package + SwiftUI)

يتصل هذا المجلد مباشرةً بنفس الخادم الخلفي (`/backend/api_server.py`) وعقد `OpenAPI 3.1` (`/contracts/openapi/v1/api-spec.yaml`) المستخدمين في تطبيق Android، مع فصل كامل للمنطق الحساس على الخادم (التصحيح، منع الغش، حساب النقاط، واشتراكات PLUS).

## البنية
- `Package.swift`: حزمة Swift 5.9 متوافقة مع iOS 16+.
- `Sources/IraqiEduSharedClient/Models.swift`: نماذج `Codable` مطابقة لعقد JSON الموحد (`snake_case` + ISO-8601 UTC).
- `Sources/IraqiEduSharedClient/IraqiEduApiClient.swift`: عميل شبكة `URLSession async/await` متكامل مع دعم التوكن ومفتاح منع تكرار المحاولة (`idempotency_key`).
- `Sources/IraqiEduApp/IraqiEduSwiftUIApp.swift`: نواة واجهة `SwiftUI` باتجاه عربي أصلي (`RightToLeft`).

## خطوات التشغيل على macOS / Xcode
1. افتح المجلد `/ios` داخل Xcode (`File -> Open -> ios/Package.swift`) أو أنشئ App Target واربطه بـ `IraqiEduSharedClient` و`IraqiEduApp`.
2. وجّه `baseURL` نحو رابط الخادم الفعلي عبر HTTPS.
3. يمكنك مستقبلاً مشاركة طبقة التحقق والنطاقات عبر Kotlin Multiplatform (`:shared`) إذا لزم توحيد منطق العميل محلياً أيضاً.
