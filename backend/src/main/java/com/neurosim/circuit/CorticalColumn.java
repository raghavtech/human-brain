package com.neurosim.circuit;

import com.neurosim.math.Info;
import com.neurosim.math.Signal;
import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;
import com.neurosim.neuron.IzhikevichPopulation;
import com.neurosim.synapse.Projection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Level 1 — a spiking cortical microcircuit: 80% regular-spiking pyramidal cells, 20% fast-spiking
 * PV interneurons (Izhikevich 2003 network, made sparse and conductance-like with synaptic time
 * constants). E→I→E loops generate PING gamma; thalamic noise yields alpha/beta when drive is low.
 *
 * <p>Neuromodulation (Hasselmo; Aston-Jones & Cohen):
 * <ul>
 *   <li>ACh: boosts thalamocortical (bottom-up) drive, suppresses recurrent E→E ("listen to the world").</li>
 *   <li>NE: multiplies input gain.</li>
 *   <li>Adenosine: tonic hyperpolarising current (sleep pressure).</li>
 *   <li>GABA / glutamate tone: scale inhibitory / excitatory efficacy.</li>
 * </ul>
 */
public class CorticalColumn {
    public final int nExc, nInh;
    private final IzhikevichPopulation exc, inh;
    private final Projection ee, ei, ie, ii;
    private final Random rng;

    public CorticalColumn(int nExc, int nInh, long seed, boolean stdp) {
        this.nExc = nExc; this.nInh = nInh;
        rng = new Random(seed);
        exc = new IzhikevichPopulation(nExc, IzhikevichPopulation.Type.RS, 1.0, rng);
        inh = new IzhikevichPopulation(nInh, IzhikevichPopulation.Type.FS, 1.0, rng);
        // total charge per neuron matched to Izhikevich (2003): Σ w·τ ≈ 200 (E) and 100 (I)
        double pE = 0.2, pI = 0.4;
        ee = new Projection(nExc, nExc, pE, 200.0 / (nExc * pE * 5), Projection.Receptor.AMPA, rng);
        ei = new Projection(nExc, nInh, pE, 200.0 / (nExc * pE * 5), Projection.Receptor.AMPA, rng);
        ie = new Projection(nInh, nExc, pI, 100.0 / (nInh * pI * 6), Projection.Receptor.GABA_A, rng);
        ii = new Projection(nInh, nInh, pI, 100.0 / (nInh * pI * 6), Projection.Receptor.GABA_A, rng);
        if (stdp) ee.enableStdp(false);
    }

    public Map<String, Object> run(double durationMs, Neuromodulators nm, double thalamicDrive, int maxRasterSpikes) {
        Effects fx = Effects.of(nm);
        double dt = 1.0;
        int steps = (int) (durationMs / dt);
        double sleepy = Math.max(nm.adenosine - 0.5, 0);
        double bottomUp = thalamicDrive * (0.6 + 0.4 * nm.acetylcholine) * fx.corticalGain();
        double recurrent = fx.excitation() * Math.max(0.3, 1 - 0.3 * (nm.acetylcholine - 1));
        ee.scale = recurrent;
        ei.scale = fx.excitation();
        ie.scale = fx.inhibition();
        ii.scale = fx.inhibition();
        double wBefore = ee.meanWeight();

        double[] lfp = new double[steps];
        double[] popRate = new double[steps];
        List<int[]> raster = new ArrayList<>();
        long eSpikes = 0, iSpikes = 0;
        boolean[] firedE = new boolean[nExc], firedI = new boolean[nInh];
        List<List<Integer>> spikeTimes = new ArrayList<>();
        for (int i = 0; i < nExc; i++) spikeTimes.add(new ArrayList<>());

        for (int t = 0; t < steps; t++) {
            double[] cEE = ee.propagate(firedE, dt), cIE = ie.propagate(firedI, dt);
            double[] cEI = ei.propagate(firedE, dt), cII = ii.propagate(firedI, dt);
            double[] inE = new double[nExc], inI = new double[nInh];
            for (int i = 0; i < nExc; i++) {
                inE[i] = 5 * bottomUp * rng.nextGaussian() + cEE[i] + cIE[i] - 3 * sleepy;
                lfp[t] += cEE[i] + cIE[i];  // LFP ~ summed synaptic currents onto pyramids
            }
            for (int i = 0; i < nInh; i++) inI[i] = 2 * bottomUp * rng.nextGaussian() + cEI[i] + cII[i];
            boolean[] newE = exc.step(inE, dt), newI = inh.step(inI, dt);
            ee.learn(firedE, newE, dt, 0, fx.plasticity());
            firedE = newE; firedI = newI;
            int cnt = 0;
            for (int i = 0; i < nExc; i++) if (firedE[i]) {
                cnt++; spikeTimes.get(i).add(t);
                if (raster.size() < maxRasterSpikes) raster.add(new int[]{t, i});
            }
            for (int i = 0; i < nInh; i++) if (firedI[i]) {
                iSpikes++;
                if (raster.size() < maxRasterSpikes) raster.add(new int[]{t, nExc + i});
            }
            eSpikes += cnt;
            popRate[t] = cnt * 1000.0 / nExc;   // Hz
            lfp[t] /= nExc;
        }

        double fs = 1000.0 / dt;
        int skip = Math.min(steps / 5, 200);   // discard initial transient
        double[] lfpSteady = java.util.Arrays.copyOfRange(lfp, skip, steps);
        double[] bands = Signal.relativeBandPowers(lfpSteady, fs);
        Map<String, Double> bandMap = new LinkedHashMap<>();
        for (int b = 0; b < bands.length; b++) bandMap.put(Signal.BANDS[b], bands[b]);

        Map<String, Object> out = new LinkedHashMap<>();
        double sec = durationMs / 1000.0;
        out.put("excRateHz", eSpikes / (nExc * sec));
        out.put("inhRateHz", iSpikes / (nInh * sec));
        out.put("peakFrequencyHz", Signal.peakFrequency(lfpSteady, fs, 3));
        out.put("bandPower", bandMap);
        out.put("synchrony", synchrony(popRate));
        out.put("meanCvIsi", meanCv(spikeTimes));
        out.put("lzComplexity", Info.lempelZivOfSignal(lfpSteady));
        out.put("stdpWeightChange", ee.meanWeight() - wBefore);
        out.put("lfp", Signal.downsample(lfp, 1000));
        out.put("populationRate", Signal.downsample(popRate, 1000));
        out.put("raster", raster);
        out.put("nExc", nExc);
        out.put("nInh", nInh);
        out.put("durationMs", durationMs);
        return out;
    }

    /** Fano-like synchrony: var(pop rate) / mean(pop rate), normalised to [0,1) by x/(1+x). */
    private static double synchrony(double[] popRate) {
        double m = Signal.mean(popRate), s = Signal.std(popRate);
        if (m == 0) return 0;
        double x = s * s / m / 100.0;
        return x / (1 + x);
    }

    private static double meanCv(List<List<Integer>> times) {
        double s = 0; int c = 0;
        for (List<Integer> ts : times) {
            if (ts.size() < 3) continue;
            double[] isi = new double[ts.size() - 1];
            for (int i = 1; i < ts.size(); i++) isi[i - 1] = ts.get(i) - ts.get(i - 1);
            double m = Signal.mean(isi);
            if (m > 0) { s += Signal.std(isi) / m; c++; }
        }
        return c == 0 ? 0 : s / c;
    }
}
