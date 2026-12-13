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

export async function getLatestAndroidRelease(): Promise<ReleaseInfo> {
  const repo = process.env.GITHUB_REPO?.trim() || "bhaskar24barmo-stack/flow";
  const configuredReleasesUrl = process.env.NEXT_PUBLIC_GITHUB_RELEASES_URL?.trim();
  const releasesPageUrl = `https://github.com/${repo}/releases`;
  const actionsUrl = `https://github.com/${repo}/actions/workflows/android-ci.yml`;
  const fallbackDownloadUrl =
    configuredReleasesUrl && configuredReleasesUrl.startsWith("https://")
      ? configuredReleasesUrl
      : releasesPageUrl;

  const fallback: ReleaseInfo = {
    version: "v0.1.0-beta",
    tagName: "v0.1.0-beta",
    publishedAt: null,
    releaseNotes:
      "WhisperFlow AI Beta (V1–V4): Floating 3D/2D orb with visible MIC badge, hold-to-talk dictation, edit-before-insert bubble, fallback voice keyboard (IME), on-device ML Kit translation, Cloud AI Chat & Rewrite, opt-in Screen Intelligence with local redaction, confirmation-gated Phone Operator, and per-app banking/password blocklist.",
    apkName: "whisperflow-ai-v0.1.0-beta.apk",
    apkSizeBytes: null,
    downloadUrl: fallbackDownloadUrl,
    releasePageUrl: releasesPageUrl,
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
        next: { revalidate: 300 },
        signal: AbortSignal.timeout(4_000),
      }
    );

    if (!res.ok) {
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
      apkName: apkAsset?.name ?? null,
      apkSizeBytes: typeof apkAsset?.size === "number" ? apkAsset.size : null,
      downloadUrl:
        apkAsset?.browser_download_url || data.html_url || fallbackDownloadUrl,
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
