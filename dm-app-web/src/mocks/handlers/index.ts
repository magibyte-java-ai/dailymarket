/* All mock API handlers. Each file implements the endpoints listed in its header (see FRONTEND.md). */
import type { RequestHandler } from "msw";
import { handlers as catalog } from "./catalog";
import { handlers as content } from "./content";
import { handlers as reviews } from "./reviews";
import { handlers as wishlist } from "./wishlist";
import { handlers as stock } from "./stock";
import { handlers as promotions } from "./promotions";
import { handlers as cart } from "./cart";
import { handlers as checkout } from "./checkout";
import { handlers as payments } from "./payments";
import { handlers as delivery } from "./delivery";
import { handlers as tracking } from "./tracking";
import { handlers as auth } from "./auth";
import { handlers as account } from "./account";
import { handlers as orders } from "./orders";
import { handlers as loyalty } from "./loyalty";
import { handlers as notifications } from "./notifications";
import { handlers as care } from "./care";
import { handlers as adminOrders } from "./admin-orders";
import { handlers as adminPeople } from "./admin-people";
import { handlers as adminCatalog } from "./admin-catalog";
import { handlers as adminMarketing } from "./admin-marketing";
import { handlers as adminContent } from "./admin-content";

export const handlers: RequestHandler[] = [
  ...catalog, ...content, ...reviews, ...wishlist, ...stock, ...promotions,
  ...cart, ...checkout, ...payments, ...delivery, ...tracking,
  ...auth, ...account, ...orders, ...loyalty, ...notifications, ...care,
  ...adminOrders, ...adminPeople, ...adminCatalog, ...adminMarketing, ...adminContent,
];
