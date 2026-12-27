/** Customer support WhatsApp number, digits only with country code. Set VITE_SUPPORT_WHATSAPP in .env (or as a Docker build arg). */
const number = ((import.meta.env.VITE_SUPPORT_WHATSAPP as string | undefined) ?? "").replace(/\D/g, "") || "60123456789";

export const WHATSAPP_URL = `https://wa.me/${number}`;
