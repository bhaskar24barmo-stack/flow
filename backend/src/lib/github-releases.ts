export interface ReleaseInfo {
  version: string;
  tagName: string;
  publishedAt: string | null;
  releaseNotes: string;
  apkName: string | null;
  apkSizeBytes: number | null;
  downloadUrl: string;
  fullApkName: string | null;
  fullApkSizeBytes: number | null;
  fullDownloadUrl: string;
  desktopExeName: string | null;
  desktopExeSizeBytes: number | null;
  desktopDownloadUrl: string | null;
  releasePageUrl: string;
  actionsUrl: string;
  isFallback: boolean;
}

interface GitHubReleaseAsset {
  name?: string;
  size?: number;
  browser_download_url?: string;
}

interface GitHubLatestReleaseResponse {
  tag_name?: string;
  name?: string;
  published_at?: string;
  body?: string;
  html_url?: string;
  assets?: GitHubReleaseAsset[];
}

const DEFAULT_FALLBACK_TAG = "v1.0.2";

async function resolveLatestTagWithoutApi(repo: string): Promise<string | null> {
  try {
    const res = await fetch(`https://github.com/${repo}/releases/latest`, {
      method: "HEAD",
      redirect: "manual",
      headers: { "User-Agent": "WhisperFlowAI-Web" },
      signal: AbortSignal.timeout(3_500),
    });
    const location = res.headers.get("location");
    if (!location) return null;
    const match = location.match(/\/releases\/tag\/([^/?#]+)/);
    return match?.[1] ?? null;
  } catch {
    return null;
  }
}

export async function getLatestAndroidRelease(): Promise<ReleaseInfo> {
  const repo = process.env.GITHUB_REPO?.trim() || "bhaskar24barmo-stack/flow";
  const configuredReleasesUrl = process.env.NEXT_PUBLIC_GITHUB_RELEASES_URL?.trim();
  const releasesPageUrl = `https://github.com/${repo}/releases`;
  const actionsUrl = `https://github.com/${repo}/actions/workflows/android-ci.yml`;

  const fallbackApkName = `whisperflow-ai-sideload-${DEFAULT_FALLBACK_TAG}.apk`;
  const directFallbackApkUrl = `https://github.com/${repo}/releases/download/${DEFAULT_FALLBACK_TAG}/${fallbackApkName}`;
  const fallbackFullApkName = `whisperflow-ai-full-${DEFAULT_FALLBACK_TAG}.apk`;
  const directFallbackFullApkUrl = `https://github.com/${repo}/releases/download/${DEFAULT_FALLBACK_TAG}/${fallbackFullApkName}`;

  const fallback: ReleaseInfo = {
    version: DEFAULT_FALLBACK_TAG,
    tagName: DEFAULT_FALLBACK_TAG,
    publishedAt: null,
    releaseNotes:
      "Flowba AI Sideload Edition (Play Protect safe) & Full Edition: customizable Mochi Jelly, Neko Cat, Kitsune Fox, Night Owl & Flowba Orb companions, non-clingy floating control dock, 1-to-1 Talk Mode with Groq Whisper + clear TTS barge-in, OpenRouter AI polish, and privacy auto-hide.",
    apkName: fallbackApkName,
    apkSizeBytes: null,
    downloadUrl: directFallbackApkUrl,
    fullApkName: fallbackFullApkName,
    fullApkSizeBytes: null,
    fullDownloadUrl: directFallbackFullApkUrl,
    desktopExeName: null,
    desktopExeSizeBytes: null,
    desktopDownloadUrl: null,
    releasePageUrl:
      configuredReleasesUrl && configuredReleasesUrl.startsWith("https://")
        ? configuredReleasesUrl
        : releasesPageUrl,
    actionsUrl,
    isFallback: true,
  };

  try {
    const res = await fetch(
      `https://api.github.com/repos/${repo}/releases?per_page=5`,
      {
        headers: {
          Accept: "application/vnd.github+json",
          "User-Agent": "WhisperFlowAI-Web",
        },
        next: { revalidate: 120 },
        signal: AbortSignal.timeout(4_000),
      }
    );

    if (!res.ok) {
      const tag = await resolveLatestTagWithoutApi(repo);
      if (tag) {
        const apkName = `whisperflow-ai-sideload-${tag}.apk`;
        const fullApkName = `whisperflow-ai-full-${tag}.apk`;
        return {
          ...fallback,
          version: tag,
          tagName: tag,
          apkName,
          downloadUrl: `https://github.com/${repo}/releases/download/${tag}/${apkName}`,
          fullApkName,
          fullDownloadUrl: `https://github.com/${repo}/releases/download/${tag}/${fullApkName}`,
          releasePageUrl: `https://github.com/${repo}/releases/tag/${tag}`,
          isFallback: false,
        };
      }
      return fallback;
    }

    const releases = (await res.json()) as GitHubLatestReleaseResponse[];
    const data =
      releases.find((r) =>
        (r.assets ?? []).some((a) => a.name?.toLowerCase().endsWith(".apk"))
      ) ?? releases[0];

    if (!data) {
      return fallback;
    }

    const apkAssets = (data.assets ?? []).filter((asset) =>
      asset.name?.toLowerCase().endsWith(".apk")
    );
    const sideloadAsset =
      apkAssets.find((asset) => asset.name?.toLowerCase().includes("sideload")) ??
      apkAssets.find((asset) => !asset.name?.toLowerCase().includes("full")) ??
      apkAssets[0];
    const fullAsset = apkAssets.find((asset) =>
      asset.name?.toLowerCase().includes("full")
    );
    const exeAssets = (data.assets ?? []).filter((asset) =>
      asset.name?.toLowerCase().endsWith(".exe")
    );
    const desktopAsset =
      exeAssets.find((asset) => asset.name?.toLowerCase().includes("portable")) ??
      exeAssets[0];

    const tagName = data.tag_name?.trim() || fallback.tagName;
    const version = data.name?.trim() || tagName;

    return {
      version,
      tagName,
      publishedAt: data.published_at ?? null,
      releaseNotes: data.body?.trim() || fallback.releaseNotes,
      apkName: sideloadAsset?.name ?? `whisperflow-ai-sideload-${tagName}.apk`,
      apkSizeBytes: typeof sideloadAsset?.size === "number" ? sideloadAsset.size : null,
      downloadUrl:
        sideloadAsset?.browser_download_url ||
        `https://github.com/${repo}/releases/download/${tagName}/whisperflow-ai-sideload-${tagName}.apk`,
      fullApkName: fullAsset?.name ?? `whisperflow-ai-full-${tagName}.apk`,
      fullApkSizeBytes: typeof fullAsset?.size === "number" ? fullAsset.size : null,
      fullDownloadUrl:
        fullAsset?.browser_download_url ||
        `https://github.com/${repo}/releases/download/${tagName}/whisperflow-ai-full-${tagName}.apk`,
      desktopExeName: desktopAsset?.name ?? null,
      desktopExeSizeBytes: typeof desktopAsset?.size === "number" ? desktopAsset.size : null,
      desktopDownloadUrl: desktopAsset?.browser_download_url ?? null,
      releasePageUrl: data.html_url || releasesPageUrl,
      actionsUrl,
      isFallback: !sideloadAsset,
    };
  } catch {
    return fallback;
  }
}

export function formatBytes(bytes: number | null): string {
  if (!bytes || bytes <= 0) return "APK package";
  const mb = bytes / (1024 * 1024);
  return `${mb.toFixed(1)} MB`;
}
