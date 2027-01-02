import type * as Preset from "@docusaurus/preset-classic";
import type { Config } from "@docusaurus/types";
import { themes as prismThemes } from "prism-react-renderer";

type DocsVersion = {
  label: string;
  branch: string;
  path: string;
  java?: string;
};

const siteUrl = "https://docs.advantagekit.org";
const docsBaseUrl = process.env.DOCS_BASE_URL || "/";
const docsVersion = process.env.DOCS_VERSION;
const docsVersions: DocsVersion[] = process.env.DOCS_VERSIONS
  ? JSON.parse(process.env.DOCS_VERSIONS)
  : [];
const defaultVersion = docsVersions.find((v) => v.path === "/");

const config: Config = {
  title: "AdvantageKit",
  favicon: "img/favicon.ico",

  // Set the production url of your site here
  url: siteUrl,
  // Set the /<baseUrl>/ pathname under which your site is served
  // For GitHub pages deployment, it is often '/<projectName>/'
  baseUrl: docsBaseUrl,
  customFields: {
    docsVersion
  },

  onBrokenLinks: "throw",
  onBrokenMarkdownLinks: "warn",

  // Even if you don't use internationalization, you can use this field to set
  // useful metadata like html lang. For example, if your site is Chinese, you
  // may want to replace "en" with "zh-Hans".
  i18n: {
    defaultLocale: "en",
    locales: ["en"]
  },

  presets: [
    [
      "classic",
      {
        docs: {
          routeBasePath: "/",
          sidebarPath: "./sidebars.ts",
          sidebarCollapsed: true
        },
        theme: {
          customCss: "./src/css/custom.css"
        }
      } satisfies Preset.Options
    ]
  ],

  themeConfig: {
    image: "img/social.png",
    ...(docsVersion && docsBaseUrl !== "/"
      ? {
          announcementBar: {
            id: `version-banner-${docsVersion}`,
            content: `You are viewing documentation for AdvantageKit ${docsVersion}. <a href="${defaultVersion?.path ?? "/"}">View the latest version${defaultVersion ? ` (${defaultVersion.label})` : ""} →</a>`,
            backgroundColor: "#fbc30c",
            textColor: "#1c1e21",
            isCloseable: false
          }
        }
      : {}),
    navbar: {
      title: "AdvantageKit Documentation",
      logo: {
        alt: "AdvantageKit Logo",
        src: "img/logo.png"
      },
      items: [
        ...(docsVersion && docsVersions.length > 0
          ? [
              {
                type: "dropdown" as const,
                label: docsVersion,
                position: "left" as const,
                items: docsVersions.map((v) => ({
                  html: v.label,
                  href: `pathname://${v.path}`,
                  autoAddBaseUrl: false,
                  target: "_self",
                  className:
                    v.label === docsVersion ? "dropdown__link--active" : undefined
                }))
              }
            ]
          : []),
        {
          href: "https://github.com/Mechanical-Advantage/AdvantageKit",
          label: "GitHub",
          position: "right"
        }
      ]
    },
    footer: {
      copyright: "Copyright © 2021-2025 FRC 6328",
      links: [
        {
          label: "Littleton Robotics",
          href: "https://littletonrobotics.org"
        },
        {
          label: "AdvantageScope",
          href: "https://docs.advantagescope.org"
        },
        {
          label: "WPILib Docs",
          href: "https://docs.wpilib.org"
        }
      ]
    },
    colorMode: {
      disableSwitch: true,
      respectPrefersColorScheme: true
    },
    prism: {
      theme: prismThemes.github,
      darkTheme: prismThemes.dracula,
      additionalLanguages: ["java", "groovy"]
    },
    algolia: {
      appId: "7JW2R5AY94",
      apiKey: "34dce56eab484e7f5d69f9a71f44f3eb",
      indexName: "advantagekit",
      ...(docsVersion
        ? {
            contextualSearch: false,
            searchParameters: {
              facetFilters: [
                "language:en",
                `docusaurus_tag:docs-default-${docsVersion}`
              ]
            }
          }
        : {})
    }
  } satisfies Preset.ThemeConfig
};

export default config;
