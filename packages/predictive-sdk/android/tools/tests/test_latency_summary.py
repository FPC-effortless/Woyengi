import csv
import tempfile
import unittest
from pathlib import Path

from latency_summary import summarize


class LatencySummaryTests(unittest.TestCase):
    def write_samples(self, values):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        path = Path(tmp.name) / "samples.csv"
        with path.open("w", newline="", encoding="utf-8") as stream:
            writer = csv.writer(stream)
            writer.writerow(["sample_ms"])
            writer.writerows([[value] for value in values])
        return path

    def test_nearest_rank_percentiles_without_trimming(self):
        path = self.write_samples(range(1, 101))
        result = summarize(path)
        self.assertEqual(result["sample_count"], 100)
        self.assertEqual(result["p50_ms"], 50)
        self.assertEqual(result["p95_ms"], 95)
        self.assertEqual(result["max_ms"], 100)

    def test_requires_at_least_one_hundred_samples(self):
        with self.assertRaisesRegex(ValueError, "at least 100"):
            summarize(self.write_samples(range(1, 100)))

    def test_rejects_non_finite_and_non_positive_values(self):
        for bad in ("nan", "inf", "-inf", "0", "-1"):
            with self.subTest(value=bad):
                with self.assertRaisesRegex(ValueError, "finite and positive"):
                    summarize(self.write_samples([1] * 99 + [bad]))

    def test_rejects_missing_column(self):
        path = self.write_samples(range(1, 101))
        path.write_text("latency\n" + "\n".join(["1"] * 100), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "exactly one column"):
            summarize(path)

    def test_rejects_unexpected_header_columns(self):
        path = self.write_samples(range(1, 101))
        path.write_text(
            "sample_ms,device_id\n" + "\n".join(f"{i},phone" for i in range(1, 101)),
            encoding="utf-8",
        )
        with self.assertRaisesRegex(ValueError, "exactly one column"):
            summarize(path)

    def test_rejects_duplicate_measurement_headers(self):
        path = self.write_samples(range(1, 101))
        path.write_text(
            "sample_ms,sample_ms\n" + "\n".join(f"{i},{i}" for i in range(1, 101)),
            encoding="utf-8",
        )
        with self.assertRaisesRegex(ValueError, "exactly one column"):
            summarize(path)

    def test_rejects_empty_file(self):
        path = self.write_samples(range(1, 101))
        path.write_text("", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "exactly one column"):
            summarize(path)


    def test_rejects_blank_data_rows(self):
        path = self.write_samples(range(1, 101))
        path.write_text(
            "sample_ms\\n" + "\\n".join(str(i) for i in range(1, 51))
            + "\\n\\n" + "\\n".join(str(i) for i in range(51, 101)),
            encoding="utf-8",
        )
        with self.assertRaisesRegex(ValueError, "empty CSV row"):
            summarize(path)

    def test_rejects_malformed_quoted_csv(self):
        path = self.write_samples(range(1, 101))
        path.write_text(
            "sample_ms\n" + "\n".join(
                '"unterminated' if i == 50 else str(i) for i in range(1, 101)
            ),
            encoding="utf-8",
        )
        with self.assertRaises(csv.Error):
            summarize(path)

    def test_rejects_extra_cells_in_data_rows(self):
        path = self.write_samples(range(1, 101))
        path.write_text(
            "sample_ms\n" + "\n".join(
                f"{i},unexpected" if i == 50 else str(i) for i in range(1, 101)
            ),
            encoding="utf-8",
        )
        with self.assertRaisesRegex(ValueError, "extra CSV fields"):
            summarize(path)


if __name__ == "__main__":
    unittest.main()
