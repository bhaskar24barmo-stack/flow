export interface ReleaseInfo {
  version: string;
  tagName: string;
  publishedAt: string | null;
  releaseNotes: string;
  apkName: string | null;
  apkSizeBytes: number | null;
  downloadUrl: string;
  releasePageUrl: string;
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
  const repo = process.env.GITHUB_REPO?.trim() || "whisperflow-ai/WhisperFlowAI";
  const configuredReleasesUrl = process.env.NEXT_PUBLIC_GITHUB_RELEASES_URL?.trim();
  const fallbackReleaseUrl =
    configuredReleasesUrl && configuredReleasesUrl.startsWith("https://")
      ? configuredReleasesUrl
      : `https://github.com/${repo}/releases`;

  const fallback: ReleaseInfo = {
    version: "v1.0.0-beta",
    tagName: "v1.0.0-beta",
    publishedAt: null,
    releaseNotes:
      "Phase 1 MVP: Floating animated assistant, hold-to-talk dictation into any app via Accessibility Service (with clipboard fallback), on-device ML Kit translation, and password-field privacy protection.",
    apkName: "whisperflow-ai-v1-universal.apk",
    apkSizeBytes: null,
    downloadUrl: fallbackReleaseUrl,
    releasePageUrl: fallbackReleaseUrl,
    isFallback: true,
  };

  try {
    const res = await fetch(
      `https://api.github.com/repos/${repo}/releases/latest`,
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

    const data = (await res.json()) as GitHubLatestReleaseResponse;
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
        apkAsset?.browser_download_url || data.html_url || fallbackReleaseUrl,
      releasePageUrl: data.html_url || fallbackReleaseUrl,
      isFallback: false,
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
