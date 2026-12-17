import { Smartphone, Layers, ScanText, Sparkles, FolderGit2, ShieldCheck, CheckCircle2 } from 'lucide-react';

const PROJECT_FILES = [
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/MainActivity.kt',
    role: 'Single-activity Compose host (Onboarding, Main, Settings)',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/service/FloatingBubbleService.kt',
    role: 'MediaProjection foreground service + WindowManager ComposeView bubble & overlays',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/capture/ScreenCaptureManager.kt',
    role: 'MediaProjection + ImageReader bitmap capture with Android 14+ callback handling',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/capture/ScreenCaptureConsentActivity.kt',
    role: 'Translucent consent trampoline calling createScreenCaptureIntent()',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/ocr/OcrHelper.kt',
    role: 'ML Kit Text Recognition v2 on-device text blocks + bounding boxes',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/translation/GeminiTranslator.kt',
    role: 'Firebase AI Logic + fallback API key Gemini client outputting pure Roman Urdu',
  },
  {
    path: 'app/src/main/java/com/romanurdu/screentranslator/ui/overlay/OverlayComposables.kt',
    role: 'Draggable edge-snapping bubble, quick menu, bounding-box & fallback result card',
  },
  {
    path: 'app/src/main/AndroidManifest.xml',
    role: 'SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE_MEDIA_PROJECTION, and service config',
  },
];

const PIPELINE_STEPS = [
  {
    icon: Smartphone,
    title: '1. Tap Floating Bubble',
    detail: 'Draggable edge-snapping bubble persists across restarts and stays above all apps.',
  },
  {
    icon: Layers,
    title: '2. Live Screen Capture',
    detail: 'Requests MediaProjection consent and captures the visible screen frame.',
  },
  {
    icon: ScanText,
    title: '3. On-Device ML Kit OCR',
    detail: 'Detects visible text blocks and exact pixel bounding boxes locally.',
  },
  {
    icon: Sparkles,
    title: '4. Pure Roman Urdu Overlay',
    detail: 'Translates via Gemini (Firebase AI Logic or Settings key) over original text boxes.',
  },
];

export default function App() {
  return (
    <div className="min-h-screen bg-[#0b1110] text-slate-100 px-6 py-10">
      <div className="mx-auto max-w-4xl space-y-8">
        <header className="rounded-2xl border border-emerald-500/25 bg-emerald-950/30 p-6">
          <div className="flex items-center gap-3 text-emerald-300 text-sm font-medium">
            <FolderGit2 className="h-4 w-4" />
            <span>Native Android Project · Kotlin + Jetpack Compose + Material 3</span>
          </div>
          <h1 className="mt-2 text-2xl sm:text-3xl font-bold tracking-tight text-white">
            Roman Urdu Screen Translator
          </h1>
          <p className="mt-2 text-sm sm:text-base text-slate-300 leading-relaxed">
            The complete native Android Studio project has been generated in this repository.
            Sync or pull from GitHub and open the root folder in Android Studio to build and install the APK.
          </p>
        </header>

        <section className="grid gap-4 sm:grid-cols-2">
          {PIPELINE_STEPS.map((step) => {
            const Icon = step.icon;
            return (
              <div
                key={step.title}
                className="rounded-xl border border-slate-800 bg-[#121b19] p-4 flex gap-3.5"
              >
                <div className="h-10 w-10 shrink-0 rounded-lg bg-emerald-500/15 text-emerald-300 flex items-center justify-center">
                  <Icon className="h-5 w-5" />
                </div>
                <div>
                  <h2 className="text-sm font-semibold text-white">{step.title}</h2>
                  <p className="mt-1 text-xs text-slate-400 leading-relaxed">{step.detail}</p>
                </div>
              </div>
            );
          })}
        </section>

        <section className="rounded-xl border border-slate-800 bg-[#121b19] p-5">
          <div className="flex items-center gap-2 text-sm font-semibold text-white mb-3">
            <ShieldCheck className="h-4 w-4 text-emerald-400" />
            <span>Android Studio &amp; Gemini Setup</span>
          </div>
          <ul className="space-y-2 text-xs sm:text-sm text-slate-300">
            <li className="flex items-start gap-2">
              <CheckCircle2 className="h-4 w-4 text-emerald-400 shrink-0 mt-0.5" />
              <span>
                <strong>Firebase AI Logic (Recommended):</strong> Place your Firebase{' '}
                <code className="text-emerald-300">google-services.json</code> inside{' '}
                <code className="text-emerald-300">app/</code> and enable Firebase AI Logic in the Firebase Console.
              </span>
            </li>
            <li className="flex items-start gap-2">
              <CheckCircle2 className="h-4 w-4 text-emerald-400 shrink-0 mt-0.5" />
              <span>
                <strong>Fallback Mode:</strong> Without <code className="text-emerald-300">google-services.json</code>,
                the project still compiles cleanly and lets you enter your Gemini API key inside the in-app Settings screen.
              </span>
            </li>
          </ul>
        </section>

        <section className="rounded-xl border border-slate-800 bg-[#121b19] p-5">
          <h2 className="text-sm font-semibold text-white mb-3">Generated Android Project Files</h2>
          <div className="divide-y divide-slate-800/80">
            {PROJECT_FILES.map((file) => (
              <div key={file.path} className="py-2.5 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-1">
                <code className="text-xs text-emerald-300 break-all">{file.path}</code>
                <span className="text-xs text-slate-400">{file.role}</span>
              </div>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}
