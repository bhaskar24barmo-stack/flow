import { handleStreamingChatRequest } from "@/lib/ai/service";
import { chatRequestSchema } from "@/lib/validation";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<Response> {
  return handleStreamingChatRequest({
    req,
    route: "/api/v1/ai/chat",
    schema: chatRequestSchema,
  });
}
