import { API } from "./config";
import { apiUrl } from "../../../utils/apiUrl";

const json = async (url, options) => {
  const res = await fetch(apiUrl(url), options);
  if (!res.ok) throw new Error(`Request failed (${res.status})`);
  return res.json();
};

/** type: "notification" | "service" | "sop" */
export const fetchNotifications = async (type) => {
  const res = await json(API.notifications, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ notification_type: type }),
  });
  return res?.status ? res.data || [] : [];
};

/** Acts (type "Acts") or ByeLaws (type "Rules") as groups of documents with their amendments. */
export const fetchActsRules = async (type) => {
  const res = await json(API.actsRules, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ type }),
  });
  if (!res?.status) throw new Error("Acts service returned no data");
  return res.data || [];
};

export const fetchUserManuals = async () => {
  const res = await json(API.userManual, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({}),
  });
  return res?.status ? res.data || [] : [];
};

/** Opens a stored document (served by the document service) in a new tab. */
export const viewDocument = async ({ documentId, objectId, serviceName = "WEBSITE_CONTENT", documentType = "CITIZ" }) => {
  const res = await fetch(apiUrl(API.fetchDocument), {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ serviceName, objectId, documentId, documentType }),
  });
  if (!res.ok) throw new Error("Failed to fetch document");
  const blob = await res.blob();
  const named = /filename="?([^";]+)/i.exec(res.headers.get("content-disposition") || "");
  const ext = (blob.type.split("/")[1] || "pdf").split(/[+;]/)[0];
  const link = document.createElement("a");
  link.href = window.URL.createObjectURL(blob);
  link.download = named ? named[1] : `document.${ext}`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => window.URL.revokeObjectURL(link.href), 60000);
};
