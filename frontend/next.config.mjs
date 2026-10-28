// In production Spring serves the export and the API at the same origin.
const development = process.env.NODE_ENV === "development";
export default {
  devIndicators: false,
  poweredByHeader: false,
  ...(development
    ? {
        async rewrites() {
          return [
            {
              source: "/api/:path*",
              destination: "http://127.0.0.1:8090/api/:path*",
            },
          ];
        },
      }
    : { output: "export" }),
};
