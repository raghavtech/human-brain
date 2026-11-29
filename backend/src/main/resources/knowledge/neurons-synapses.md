# Neurons, synapses and plasticity

## Neuron models
The Hodgkin–Huxley model (1952) describes the action potential with voltage-gated sodium and potassium conductances — four coupled differential equations. The leaky integrate-and-fire neuron reduces this to a single membrane equation with a threshold and reset, and has a closed-form firing-rate curve. Izhikevich (2003) introduced a two-variable model, dv/dt = 0.04v² + 5v + 140 − u + I and du/dt = a(bv − u), which reproduces regular spiking, bursting, chattering, fast spiking, low-threshold spiking and thalamocortical firing at very low computational cost, making it suitable for large-scale emulation.

## Cell types
About 80% of cortical neurons are excitatory pyramidal cells. Inhibitory interneurons include parvalbumin-positive fast-spiking basket cells (perisomatic inhibition, gamma rhythms), somatostatin-positive cells (dendritic inhibition) and VIP cells (disinhibition).

## Synaptic transmission
AMPA receptors mediate fast excitation (decay ~5 ms). NMDA receptors are slow (~100 ms), voltage-dependent through magnesium block, and act as coincidence detectors that trigger plasticity. GABA-A receptors mediate fast inhibition, GABA-B slow inhibition.

## Plasticity
Spike-timing-dependent plasticity (STDP) strengthens a synapse when the presynaptic spike precedes the postsynaptic spike within ~20 ms and weakens it for the reverse order (Bi & Poo 1998). Three-factor learning rules combine STDP-tagged eligibility traces with a neuromodulatory signal such as dopamine, solving the distal reward problem (Izhikevich 2007; Frémaux & Gerstner 2016). Homeostatic synaptic scaling keeps firing rates within a stable range (Turrigiano 2008).

## Scale of the human brain
The human brain contains about 86 billion neurons (Azevedo et al. 2009) and on the order of 10^14–10^15 synapses. Full cellular-level emulation is far beyond current capability; the largest connectome reconstructions cover a cubic millimetre of human cortex (Shapson-Coe et al. 2024) and the complete adult fruit-fly brain (~140,000 neurons; FlyWire 2024).
