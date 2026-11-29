# Decision-making, reward and the basal ganglia

## Reinforcement learning in the brain
Temporal-difference learning computes a prediction error δ = r + γV(s′) − V(s). Phasic dopamine matches δ closely (Schultz et al. 1997), making the dopamine system a biological implementation of actor–critic reinforcement learning: the ventral striatum acts as critic (value), the dorsal striatum as actor (policy).

## Direct and indirect pathways
Striatal medium spiny neurons expressing D1 receptors form the direct pathway, which disinhibits the thalamus via GPi/SNr and facilitates action ("Go"). Neurons expressing D2 receptors form the indirect pathway, which suppresses action ("NoGo"). Dopamine bursts strengthen Go and weaken NoGo synapses; dips do the opposite (Frank 2005). The OpAL model (Collins & Frank 2014) shows that tonic dopamine changes the relative weighting of Go and NoGo at choice: high dopamine emphasises benefits and promotes risky choices, low dopamine emphasises costs. This explains why Parkinson's patients off medication learn better from negative outcomes and on medication learn better from positive outcomes, and why dopamine agonists can induce pathological gambling.

## Evidence accumulation
Perceptual decisions are well described by the drift-diffusion model: noisy evidence accumulates until it reaches a bound (Ratcliff & McKoon 2008). The drift rate reflects evidence quality and attention; the bound reflects caution and trades speed for accuracy. Neurons in lateral intraparietal cortex show ramping activity consistent with accumulation (Shadlen & Newsome 2001). The subthalamic nucleus raises the decision threshold during conflict (Frank 2006); urgency and arousal lower it.

## Exploration versus exploitation
Softmax choice with a temperature parameter captures the trade-off between exploiting the best known option and exploring. Higher tonic locus coeruleus activity is associated with exploration and disengagement from the current task (Aston-Jones & Cohen 2005); frontopolar cortex is engaged during directed exploration (Daw et al. 2006).
