export function fileToBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(",")[1] ?? "");
    reader.onerror = () => reject(new Error("The file could not be read."));
    reader.readAsDataURL(file);
  });
}

// Shows a moment in the company's chosen date format (see Company settings).
export function formatMoment(
  iso: string,
  format: string,
  timeZone?: string,
  withTime = false,
): string {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat("en-GB", {
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hourCycle: "h23",
      timeZone,
    })
      .formatToParts(new Date(iso))
      .map((p) => [p.type, p.value]),
  );
  const month = new Intl.DateTimeFormat("en-GB", {
    month: "short",
    timeZone,
  }).format(new Date(iso));
  const date =
    format === "DD/MM/YYYY"
      ? `${parts.day}/${parts.month}/${parts.year}`
      : format === "MM/DD/YYYY"
        ? `${parts.month}/${parts.day}/${parts.year}`
        : format === "YYYY-MM-DD"
          ? `${parts.year}-${parts.month}-${parts.day}`
          : `${parts.day} ${month} ${parts.year}`;
  return withTime ? `${date}, ${parts.hour}:${parts.minute}` : date;
}

export const sentence = (code: string) => {
  const text = code.replaceAll(/[._]/g, " ");
  return text.charAt(0).toUpperCase() + text.slice(1);
};
