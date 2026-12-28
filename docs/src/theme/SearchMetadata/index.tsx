import useDocusaurusContext from "@docusaurus/useDocusaurusContext";
import SearchMetadata from "@theme-original/SearchMetadata";
import type SearchMetadataType from "@theme/SearchMetadata";
import type { WrapperProps } from "@docusaurus/types";
import type { ReactNode } from "react";

type Props = WrapperProps<typeof SearchMetadataType>;

export default function SearchMetadataWrapper(props: Props): ReactNode {
  const { siteConfig } = useDocusaurusContext();
  const docsVersion = siteConfig.customFields?.docsVersion as string | undefined;

  return (
    <SearchMetadata
      {...props}
      version={docsVersion ?? props.version}
      tag={docsVersion ? `docs-default-${docsVersion}` : props.tag}
    />
  );
}
