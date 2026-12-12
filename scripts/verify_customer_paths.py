"""Run related scenarios with one new buyer, keeping the complete DEV smoke under the registration limit."""
from refinement_fixtures import Client
import verify_assistant
import verify_cart_saved
import verify_order_shipment
import verify_order_reviews
import verify_recent_views
import verify_stock_arrival


def main():
    buyer = Client()
    buyer.fresh()
    # Cart tests end empty. Check assistant privacy before this buyer creates an order.
    verify_cart_saved.main(buyer)
    verify_assistant.main(buyer)
    verify_order_shipment.main(other=buyer)
    other = Client()
    other.login("dev-buyer", "DevBuyer-2026!")
    verify_recent_views.main(buyer, other)
    verify_stock_arrival.main(buyer, other)
    verify_order_reviews.main(buyer=buyer, other=other)


if __name__ == "__main__":
    main()
