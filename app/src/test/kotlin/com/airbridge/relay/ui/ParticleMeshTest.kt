package com.airbridge.relay.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticleMeshTest {
    @Test fun cloudMaintainsItsPointCountAndBounds() {
        val mesh = ParticleMesh()
        for (step in 0..180) {
            mesh.project(step / 7f, (step % 15) / 14f)
            assertEquals(ParticleMesh.SIZE * 2, mesh.counts.sum())
            for (band in mesh.counts.indices) {
                assertEquals(0, mesh.counts[band] % 2)
                for (i in 0 until mesh.counts[band]) {
                    assertTrue(mesh.points[band][i].isFinite())
                    assertTrue(kotlin.math.abs(mesh.points[band][i]) <= 1.2f)
                }
            }
        }
    }

    @Test fun sameProjectionIsDeterministicAndReturnsAfterRipple() {
        val mesh = ParticleMesh()
        mesh.project(.34f, 1f)
        val counts = mesh.counts.clone()
        val initial = mesh.points.mapIndexed { band, points -> points.copyOf(counts[band]) }
        mesh.project(.34f, .45f)
        assertTrue(mesh.counts.indices.any { band ->
            counts[band] != mesh.counts[band] ||
                !initial[band].contentEquals(mesh.points[band].copyOf(mesh.counts[band]))
        })
        mesh.project(.34f, 1f)
        assertArrayEquals(counts, mesh.counts)
        for (band in counts.indices) {
            assertArrayEquals(initial[band], mesh.points[band].copyOf(counts[band]), 0f)
        }
    }
}
