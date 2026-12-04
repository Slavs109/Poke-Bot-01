import unittest
from clothing_deals import deal_details
from deal_sites import parse

class DealQualityTests(unittest.TestCase):
    def test_price_pair(self):
        self.assertEqual(deal_details("Men's jacket $40 ( $100)")["discount"], 60)
    def test_percent(self):
        self.assertEqual(deal_details("Men's jeans 50% off")["discount"], 50)
    def test_reject_ambiguous(self):
        for title in ("Up to 80% off", "20% off or 70% off", "99% off $90 was $100", "10% off"):
            self.assertIsNone(deal_details(title))
    def test_rss(self):
        data = b"<rss><channel><item><title>Men's jacket $40 was $100</title><link>https://example.com/deal</link></item></channel></rss>"
        deal = list(parse(data, "test"))[0]
        self.assertEqual(deal["advertised_max_discount"], 60)
        self.assertFalse(deal["verified"])

if __name__ == "__main__":
    unittest.main()
