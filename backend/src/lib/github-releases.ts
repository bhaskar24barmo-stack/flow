export interface ReleaseInfo {
  version: string;
  tagName: string;
  publishedAt: string | null;
  releaseNotes: string;
  apkName: string | null;
  apkSizeBytes: number | null;
  downloadUrl: string;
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

const DEFAULT_FALLBACK_TAG = "v0.1.0-beta";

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

  const fallbackApkName = `whisperflow-ai-${DEFAULT_FALLBACK_TAG}.apk`;
  const directFallbackApkUrl = `https://github.com/${repo}/releases/download/${DEFAULT_FALLBACK_TAG}/${fallbackApkName}`;

  const fallback: ReleaseInfo = {
    version: DEFAULT_FALLBACK_TAG,
    tagName: DEFAULT_FALLBACK_TAG,
    publishedAt: null,
    releaseNotes:
      "WhisperFlow AI Beta (V1–V4): Floating 3D/2D orb with visible MIC badge, hold-to-talk dictation, edit-before-insert bubble, fallback voice keyboard (IME), on-device ML Kit translation, Cloud AI Chat & Rewrite, opt-in Screen Intelligence with local redaction, confirmation-gated Phone Operator, and per-app banking/password blocklist.",
    apkName: fallbackApkName,
    apkSizeBytes: null,
    downloadUrl: directFallbackApkUrl,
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
        const apkName = `whisperflow-ai-${tag}.apk`;
        return {
          ...fallback,
          version: tag,
          tagName: tag,
          apkName,
          downloadUrl: `https://github.com/${repo}/releases/download/${tag}/${apkName}`,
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

    const apkAsset = (data.assets ?? []).find((asset) =>
      asset.name?.toLowerCase().endsWith(".apk")
    );

    const tagName = data.tag_name?.trim() || fallback.tagName;
    const version = data.name?.trim() || tagName;

    return {
      version,
      tagName,
      publishedAt: data.published_at ?? null,
      releaseNotes: data.body?.trim() || fallback.releaseNotes,
      apkName: apkAsset?.name ?? fallbackApkName,
      apkSizeBytes: typeof apkAsset?.size === "number" ? apkAsset.size : null,
      downloadUrl:
        apkAsset?.browser_download_url ||
        `https://github.com/${repo}/releases/download/${tagName}/whisperflow-ai-${tagName}.apk`,
      releasePageUrl: data.html_url || releasesPageUrl,
      actionsUrl,
      isFallback: !apkAsset,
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
