# Predictive coding and the free-energy principle

## Perception as inference
Helmholtz described perception as unconscious inference. Predictive coding formalises this: higher cortical areas send predictions down the hierarchy, lower areas send back only prediction errors, and beliefs update to minimise error (Rao & Ballard 1999). Friston's free-energy principle generalises this: the brain minimises variational free energy, an upper bound on surprise, by updating beliefs (perception) and by acting to make predictions come true (active inference) (Friston 2010).

## Precision weighting
Prediction errors are weighted by their precision (inverse variance). Attention is proposed to be the optimisation of precision (Feldman & Friston 2010). Neuromodulators are candidates for encoding precision: acetylcholine for sensory precision, dopamine for the precision of action-related beliefs, noradrenaline for unexpected uncertainty.

## Hallucinations and delusions
If priors are too precise relative to sensory evidence, perception is driven by expectation — a proposed mechanism of hallucinations (Corlett et al. 2019; Powers et al. 2017, conditioned hallucinations). Conversely, aberrantly precise low-level prediction errors may produce the sense that ordinary events are significant (aberrant salience) in early psychosis.

## Psychedelics: REBUS
The REBUS model (relaxed beliefs under psychedelics; Carhart-Harris & Friston 2019) proposes that 5-HT2A agonism decreases the precision of high-level priors, freeing bottom-up information and increasing the entropy of spontaneous brain activity — the "entropic brain" hypothesis (Carhart-Harris et al. 2014). Psychedelics increase Lempel–Ziv complexity of MEG/EEG signals (Schartner et al. 2017) and reduce DMN integrity.

## Mathematics
For a linear Gaussian model x = Wμ + ε with prior μ ~ N(μ₀, Π_p⁻¹) and noise precision Π_s, free energy is F = ½Π_s‖x − Wμ‖² + ½Π_p‖μ − μ₀‖² + const. Gradient descent gives dμ/dt = Π_s Wᵀ(x − Wμ) − Π_p(μ − μ₀), whose fixed point is the Bayesian posterior mean μ* = (Π_s WᵀW + Π_p I)⁻¹(Π_s Wᵀx + Π_p μ₀).
