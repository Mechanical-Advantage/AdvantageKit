import type { WrapperProps } from "@docusaurus/types";
import useBaseUrl from "@docusaurus/useBaseUrl";
import SearchBar from "@theme-original/SearchBar";
import type SearchBarType from "@theme/SearchBar";
import translations from "@theme/SearchTranslations";
import type { ReactNode } from "react";

type Props = WrapperProps<typeof SearchBarType>;

export default function SearchBarWrapper(props: Props): ReactNode {
  const javadocSearchUrl = useBaseUrl("/javadoc/search.html");

  return (
    <SearchBar
      {...props}
      getMissingResultsUrl={({ query }) =>
        `${javadocSearchUrl}?q=${encodeURIComponent(query)}`
      }
      translations={{
        ...translations,
        modal: {
          ...translations.modal,
          noResultsScreen: {
            ...translations.modal?.noResultsScreen,
            reportMissingResultsText: "Looking for a specific class or method?",
            reportMissingResultsLinkText: "Search the API docs."
          }
        }
      }}
    />
  );
}
