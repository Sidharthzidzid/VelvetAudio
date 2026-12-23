package com.velvetaudio.player

import com.velvetaudio.player.data.remote.youtube.BestPartAnalyzer
import com.velvetaudio.player.domain.model.SyncedLyricLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BestPartAnalyzerTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `extractMostReplayedPeakMs reads modern macroMarkersListEntity heatmap and skips intro spike`() {
        val payload = """
            {
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "payload": {
                        "macroMarkersListEntity": {
                          "markersList": {
                            "markerType": "MARKER_TYPE_HEATMAP",
                            "markers": [
                              { "startMillis": "0", "durationMillis": "3000", "intensityScoreNormalized": 0.99 },
                              { "startMillis": "30000", "durationMillis": "3000", "intensityScoreNormalized": 0.42 },
                              { "startMillis": "72000", "durationMillis": "3000", "intensityScoreNormalized": 0.92 },
                              { "startMillis": "75000", "durationMillis": "3000", "intensityScoreNormalized": 0.88 },
                              { "startMillis": "195000", "durationMillis": "3000", "intensityScoreNormalized": 0.95 }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val root = json.parseToJsonElement(payload).jsonObject
        val peakMs = BestPartAnalyzer.extractMostReplayedPeakMs(root, trackDurationMs = 200_000L)
        assertEquals(72_000L, peakMs)
    }

    @Test
    fun `extractMostReplayedPeakMs reads legacy heatMarkerRenderer markers`() {
        val payload = """
            {
              "playerOverlays": {
                "playerOverlayRenderer": {
                  "decoratedPlayerBarRenderer": {
                    "multiMarkersPlayerBarRenderer": {
                      "markersMap": [
                        {
                          "key": "HEATSEEKER",
                          "value": {
                            "heatmap": {
                              "heatmapRenderer": {
                                "heatMarkers": [
                                  { "heatMarkerRenderer": { "timeRangeStartMillis": 25000, "markerDurationMillis": 2500, "heatMarkerIntensityScoreNormalized": 0.35 } },
                                  { "heatMarkerRenderer": { "timeRangeStartMillis": 64000, "markerDurationMillis": 2500, "heatMarkerIntensityScoreNormalized": 0.94 } },
                                  { "heatMarkerRenderer": { "timeRangeStartMillis": 66500, "markerDurationMillis": 2500, "heatMarkerIntensityScoreNormalized": 0.90 } }
                                ]
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val root = json.parseToJsonElement(payload).jsonObject
        val peakMs = BestPartAnalyzer.extractMostReplayedPeakMs(root, trackDurationMs = 180_000L)
        assertEquals(64_000L, peakMs)
    }

    @Test
    fun `extractMostReplayedPeakMs returns null when intensities are below threshold`() {
        val payload = """
            {
              "heatMarkers": [
                { "heatMarkerRenderer": { "timeRangeStartMillis": 30000, "markerDurationMillis": 2500, "heatMarkerIntensityScoreNormalized": 0.12 } }
              ]
            }
        """.trimIndent()
        val root = json.parseToJsonElement(payload).jsonObject
        assertNull(BestPartAnalyzer.extractMostReplayedPeakMs(root, trackDurationMs = 180_000L))
    }

    @Test
    fun `findChorusHookMs detects first entry of repeated chorus block`() {
        val lines = listOf(
            SyncedLyricLine(6_000L, 10_000L, "Verse one opening line"),
            SyncedLyricLine(12_000L, 18_000L, "Building up toward the drop"),
            SyncedLyricLine(46_000L, 50_000L, "Hold me close inside the neon light"),
            SyncedLyricLine(50_500L, 55_000L, "We can dance until the morning comes"),
            SyncedLyricLine(80_000L, 86_000L, "Second verse tells another story"),
            SyncedLyricLine(112_000L, 117_000L, "Hold me close inside the neon light"),
            SyncedLyricLine(117_500L, 122_000L, "We can dance until the morning comes")
        )
        val hookMs = BestPartAnalyzer.findChorusHookMs(lines, trackDurationMs = 180_000L)
        assertEquals(46_000L, hookMs)
    }
}
