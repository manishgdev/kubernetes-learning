# Kubernetes Learning — Day 1: Fundamentals and Cluster Architecture

> **Goal:** Understand how Kubernetes works, identify its core components, inspect a k3d cluster with kubectl and k9s, and practise diagnosing a common Pod failure.
>
> **Environment:** Kubernetes installed locally with k3d. Commands assume kubectl and k9s are available and your kubeconfig points to the intended cluster.

## Learning outcomes

By the end of Day 1, you should be able to:

- Explain why Kubernetes is used and what orchestration means.
- Describe the responsibilities of the control plane and worker nodes.
- Explain how a Deployment results in Pods being created and maintained.
- Distinguish a Pod, ReplicaSet, Deployment, Node, Namespace and Cluster.
- Explain desired state, actual state and reconciliation.
- Inspect resources using kubectl and navigate the same resources using k9s.
- Diagnose a deliberately broken image pull using Pod details and Events.

## 1. Why Kubernetes?

Containers package an application and its runtime dependencies, but running containers reliably across multiple machines introduces operational challenges:

- **Scheduling:** Which machine should run each workload?
- **Recovery:** What happens when a container or machine fails?
- **Scaling:** How do we increase or decrease application instances?
- **Networking:** How do workloads discover and communicate with each other?
- **Configuration:** How do we provide environment-specific settings and secrets?
- **Rollouts:** How do we deploy a new version while controlling disruption?

Kubernetes is a container orchestration platform. You declare the state you want, and Kubernetes continually works to make the running cluster match that state.

For example, you can declare that an application should have three replicas. Kubernetes attempts to keep three matching Pods running, replacing Pods when necessary.

## 2. Kubernetes architecture

A Kubernetes cluster consists of a **control plane** and one or more **worker nodes**. In a local k3d environment, these components run inside Docker containers, but the logical architecture is the same.

### Architecture diagram

```mermaid
flowchart TB
    U["You / kubectl / k9s"] --> API["kube-apiserver"]
    subgraph CP["Control plane"]
      API <--> ETCD[("etcd: cluster state")]
      SCH["kube-scheduler"]
      CM["kube-controller-manager"]
      API <--> SCH
      API <--> CM
    end
    subgraph W1["Worker node"]
      KL1["kubelet"] --> CR1["Container runtime"]
      KP1["kube-proxy / service networking"]
      CR1 --> P1["Application Pods"]
    end
    subgraph W2["Worker node"]
      KL2["kubelet"] --> CR2["Container runtime"]
      KP2["kube-proxy / service networking"]
      CR2 --> P2["Application Pods"]
    end
    API <--> KL1
    API <--> KL2
    API --> KP1
    API --> KP2
```

The diagram is conceptual: controllers and the scheduler watch API objects, and the kubelet works on Pods assigned to its node. Some Kubernetes distributions use a different networking implementation or omit kube-proxy.

### 2.1 Control plane

The control plane manages the cluster.

| Component | Responsibility |
|---|---|
| kube-apiserver | Exposes the Kubernetes API. kubectl and other components communicate with the cluster through this API. |
| etcd | Distributed key-value store holding Kubernetes cluster state and configuration. |
| kube-scheduler | Watches for Pods that do not yet have a node assigned and selects a suitable node. |
| kube-controller-manager | Runs controllers that observe cluster state and work to move it towards the desired state. |
| cloud-controller-manager | Optional component that integrates Kubernetes with a cloud provider. |

Important distinction: the API server is the front door to the Kubernetes API. Components generally watch and update API objects; they do not form one long synchronous function call.

### 2.2 Worker node

Worker nodes run application workloads.

| Component | Responsibility |
|---|---|
| kubelet | Node agent that makes sure the containers described by assigned Pod specifications are running and healthy. |
| Container runtime | Runs containers. Examples include containerd and CRI-O. |
| kube-proxy | Implements Service network behaviour on many cluster configurations. Some networking implementations provide equivalent functionality without kube-proxy. |

A **Pod** is the smallest deployable Kubernetes workload unit. A Pod contains one or more tightly coupled containers that share network identity and can share storage volumes.

### 2.3 What happens when you apply a Deployment?

Consider this command:

~~~bash
kubectl apply -f deployment.yaml
~~~

At a high level:

1. kubectl sends the Deployment specification to the API server.
2. The API server validates the request and persists the object in etcd.
3. The Deployment controller observes the new Deployment and creates or updates a ReplicaSet.
4. The ReplicaSet controller observes the replica requirement and creates Pod objects.
5. The scheduler notices Pods without assigned nodes and selects suitable nodes.
6. The API server records the scheduling decisions.
7. The kubelet on each selected node observes its assigned Pods and asks the container runtime to start their containers.
8. Kubernetes controllers continue reconciling the observed state against the desired state.

### Deployment creation flow

```mermaid
flowchart TD
    A["kubectl apply -f deployment.yaml"] --> B["API server validates request"]
    B --> C[("Persist Deployment in etcd")]
    C --> D["Deployment controller"]
    D --> E["Creates / updates ReplicaSet"]
    E --> F["ReplicaSet controller creates Pod objects"]
    F --> G["Scheduler assigns Pods to nodes"]
    G --> H["kubelet observes assigned Pods"]
    H --> I["Container runtime starts containers"]
    I --> J["Pod becomes Running / Ready when checks pass"]
```

The arrows show the broad flow of object creation and node execution, not a single synchronous call chain.

This process is **asynchronous**. The command submitting an object does not mean that the application is already ready to serve traffic.

## 3. Core Kubernetes objects

| Object | What it represents |
|---|---|
| Cluster | The complete Kubernetes environment: control plane and worker nodes. |
| Node | A machine (physical, virtual, or container-backed in local setups) that runs Pods. |
| Namespace | A logical scope for names and many namespaced resources within a cluster. |
| Pod | The smallest deployable workload unit; contains one or more containers. |
| ReplicaSet | Maintains a requested number of matching Pod replicas. |
| Deployment | Manages stateless application rollouts and ReplicaSets. |

### Deployment, ReplicaSet and Pod relationship

A Deployment manages a ReplicaSet; the ReplicaSet maintains the desired number of Pods.

~~~text
Deployment: nginx
    |
    +-- ReplicaSet: nginx-<generated-suffix>
            |
            +-- Pod: nginx-<generated-suffix>-<generated-suffix>
            +-- Pod: nginx-<generated-suffix>-<generated-suffix>
            +-- Pod: nginx-<generated-suffix>-<generated-suffix>
~~~

### Resource ownership diagram

```mermaid
flowchart TD
    D["Deployment: nginx"] --> R["ReplicaSet"]
    R --> P1["Pod 1"]
    R --> P2["Pod 2"]
    R --> P3["Pod 3"]
```

You usually manage stateless application replicas through Deployments rather than creating individual Pods manually.

## 4. Desired state and reconciliation

Kubernetes is declarative. You describe the state you want, rather than writing a sequence of instructions for every recovery scenario.

Example desired state:

- Application image: nginx:1.27
- Replicas: 3

If one Pod is deleted, the ReplicaSet observes that fewer than three matching Pods exist and creates a replacement. If a container exits, the kubelet and applicable workload controllers work to restore the declared state.

### Reconciliation loop

```mermaid
flowchart TD
    A["Desired state: 3 replicas"] --> C["Controller observes resources"]
    B["Actual state: 2 replicas"] --> C
    C --> D{"Do they match?"}
    D -- "No" --> E["Take corrective action: create a Pod"]
    E --> F["Actual state moves towards 3 replicas"]
    F --> C
    D -- "Yes" --> G["Keep watching for changes"]
    G --> C
```

This repeated process is called **reconciliation**.

Remember:

- **Desired state:** what the Kubernetes API objects specify should exist.
- **Actual state:** what is currently happening in the cluster.
- **Controller:** observes differences and takes action to reduce them.

## 5. Check your local cluster

Start by confirming that your tools and cluster are available.

~~~bash
kubectl version
kubectl cluster-info
kubectl get nodes -o wide
kubectl get namespaces
kubectl config current-context
kubectl config get-contexts
~~~

If you have multiple contexts, verify the current context before changing resources. A command sent to the wrong cluster can have unintended consequences.

Useful inspection commands:

~~~bash
# List common resource types in the current namespace
kubectl get pods
kubectl get deployments
kubectl get replicasets
kubectl get services

# List resources across all namespaces
kubectl get pods -A
kubectl get deployments -A

# Inspect a node or another resource in detail
kubectl describe node <node-name>
kubectl describe pod <pod-name>

# Show resource definitions
kubectl get pod <pod-name> -o yaml
kubectl get pod <pod-name> -o json

# Discover the fields supported by an API resource
kubectl explain pod
kubectl explain pod.spec
kubectl explain deployment.spec
~~~

Replace values in angle brackets with names returned by your cluster. Do not type the angle brackets themselves.

## 6. Daily k9s practice

k9s is a terminal UI for navigating and operating Kubernetes resources. Use it alongside kubectl: kubectl helps you learn exact commands and automation; k9s makes it quick to browse resources and inspect cluster state.

Launch it:

~~~bash
k9s
~~~

Common navigation:

| Key / command | Purpose |
|---|---|
| :pods | View Pods |
| :nodes | View Nodes |
| :deploy | View Deployments |
| :rs | View ReplicaSets |
| :ns | View Namespaces |
| :svc | View Services |
| :events | View Events, if supported by your installed k9s version |
| :secrets | View Secrets |
| :configmaps | View ConfigMaps |
| Enter | Open or drill into the selected resource |
| Esc | Go back |
| : | Enter a resource command |
| / | Filter the current resource list |
| ? | Show available shortcuts for the current view |
| q | Quit the current view / exit |

Shortcut availability can vary by k9s version and current view. Use the built-in help (?); avoid deleting or editing resources until you understand the selected object and namespace.

**Day 1 k9s exercise**

1. Open k9s and view Nodes.
2. Switch to Pods and inspect the namespaces.
3. Open a Pod and inspect its details.
4. Navigate to Deployments and ReplicaSets.
5. Use the namespace view to understand where resources live.
6. Find the Events view and look for recent cluster activity.

## 7. Hands-on lab: create and manage an Nginx Deployment

Create a dedicated namespace so that the lab resources are isolated.

~~~bash
kubectl create namespace day1-learning
kubectl config set-context --current --namespace=day1-learning
~~~

The context namespace setting affects subsequent kubectl commands that do not specify a namespace. You can always pass -n day1-learning explicitly.

Create a file named **deployment.yaml**:

~~~yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: nginx
  namespace: day1-learning
  labels:
    app: nginx
spec:
  replicas: 3
  selector:
    matchLabels:
      app: nginx
  template:
    metadata:
      labels:
        app: nginx
    spec:
      containers:
        - name: nginx
          image: nginx:1.27
          ports:
            - name: http
              containerPort: 80
~~~

Apply and inspect:

~~~bash
kubectl apply -f deployment.yaml
kubectl get deployments
kubectl get replicasets
kubectl get pods -o wide
kubectl describe deployment nginx
~~~

Wait for the rollout:

~~~bash
kubectl rollout status deployment/nginx
~~~

### Experiment A: delete one Pod

List the Pods, then delete one Pod by its actual name:

~~~bash
kubectl get pods
kubectl delete pod <one-nginx-pod-name>
kubectl get pods -w
~~~

Observe that the ReplicaSet creates a replacement Pod. This demonstrates reconciliation.

### Experiment B: scale the Deployment

~~~bash
kubectl scale deployment/nginx --replicas=5
kubectl get pods
kubectl get deployment nginx
~~~

You should see Kubernetes work towards five replicas.

### Repeat in k9s

Open k9s, navigate to Deployments and Pods, and observe the replica count and Pod replacement. Use the help screen to identify the safe actions available in your version.

## 8. Debugging lab: trigger and diagnose ImagePullBackOff

A common early troubleshooting task is diagnosing an image that Kubernetes cannot pull.

Create **broken-deployment.yaml**:

~~~yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: broken-nginx
  namespace: day1-learning
spec:
  replicas: 1
  selector:
    matchLabels:
      app: broken-nginx
  template:
    metadata:
      labels:
        app: broken-nginx
    spec:
      containers:
        - name: nginx
          image: nginx:this-tag-does-not-exist
          ports:
            - containerPort: 80
~~~

Apply it:

~~~bash
kubectl apply -f broken-deployment.yaml
kubectl get pods -w
~~~

The Pod may move through states such as ErrImagePull and ImagePullBackOff. Exact timing and displayed messages can vary.

### Troubleshooting workflow

**Step 1 — Find the affected Pod**

~~~bash
kubectl get pods
~~~

**Step 2 — Inspect the Pod**

~~~bash
kubectl describe pod <broken-pod-name>
~~~

Look at the Events section near the bottom. It commonly gives the most useful reason for an image-pull failure.

**Step 3 — Inspect recent namespace events**

~~~bash
kubectl get events --sort-by=.metadata.creationTimestamp
~~~

**Step 4 — Check the image name and tag**

The lab intentionally uses a tag that does not exist. In real incidents, also check registry reachability, authentication, image pull secrets, network access, rate limits and certificate configuration.

**Step 5 — Fix the Deployment**

~~~bash
kubectl set image deployment/broken-nginx nginx=nginx:1.27
kubectl rollout status deployment/broken-nginx
kubectl get pods
~~~

**Step 6 — Verify the final state**

~~~bash
kubectl get deployment broken-nginx
kubectl describe deployment broken-nginx
~~~

### Debugging principles to remember

- Start with **kubectl get** to identify the affected resource and status.
- Use **kubectl describe** to inspect conditions and Events.
- Events often explain why scheduling, image pulls, mounts or probes are failing.
- Check logs when a container has started and the application itself is failing.
- A Pod in ImagePullBackOff may not have application logs because its container never started successfully.

## 9. Useful Day 1 command reference

~~~bash
# Cluster and context
kubectl cluster-info
kubectl get nodes -o wide
kubectl config current-context
kubectl config get-contexts

# Namespaces and resources
kubectl get namespaces
kubectl get all -n day1-learning
kubectl get pods -A
kubectl get pods -o wide
kubectl get deployments
kubectl get replicasets

# Inspect and troubleshoot
kubectl describe pod <pod-name>
kubectl get pod <pod-name> -o yaml
kubectl get events --sort-by=.metadata.creationTimestamp
kubectl logs <pod-name>
kubectl logs <pod-name> -c <container-name>

# Workload operations
kubectl apply -f deployment.yaml
kubectl rollout status deployment/nginx
kubectl scale deployment/nginx --replicas=5
kubectl delete pod <pod-name>

# Clean up the lab when finished
kubectl delete namespace day1-learning
kubectl config set-context --current --namespace=default
~~~

Note: kubectl logs works only when a container has logs available. For a previous crashed container instance, try kubectl logs <pod-name> --previous, where supported and applicable.

## 10. Knowledge check — Day 1

Try answering these without looking at the earlier sections.

1. What problem does Kubernetes solve that a container runtime alone does not?
2. What is the role of kube-apiserver?
3. Where is Kubernetes cluster state stored?
4. Which component selects a node for an unscheduled Pod?
5. Which component runs on a worker node and ensures assigned Pods are running?
6. What is the smallest deployable Kubernetes workload unit?
7. What is the relationship between a Deployment and a ReplicaSet?
8. What happens when you delete a Pod managed by a ReplicaSet?
9. Explain desired state versus actual state.
10. What is reconciliation?
11. Which command shows detailed Pod information and Events?
12. Where would you look first to understand why an image cannot be pulled?
13. What is a Namespace used for?
14. Why should you check the current kubectl context before applying manifests?
15. What is one benefit of using k9s alongside kubectl?

## 11. Completion checklist

- [ ] I can explain the control plane and worker-node components.
- [ ] I understand the roles of Pod, ReplicaSet and Deployment.
- [ ] I can explain desired state and reconciliation.
- [ ] I checked my cluster, nodes, namespaces and current context.
- [ ] I created an Nginx Deployment with three replicas.
- [ ] I deleted a Pod and observed its replacement.
- [ ] I scaled the Deployment to five replicas.
- [ ] I navigated Nodes, Pods, Deployments and ReplicaSets in k9s.
- [ ] I reproduced ImagePullBackOff and diagnosed it using describe and Events.
- [ ] I corrected the image and verified the rollout.
- [ ] I answered the 15 knowledge-check questions.

## 12. Suggested study routine

| Activity | Time |
|---|---:|
| Read concepts and draw the architecture from memory | 35 min |
| Practise kubectl commands | 40 min |
| Practise the same inspection tasks in k9s | 35 min |
| Run the hands-on and failure/debugging labs | 30 min |
| Revision and knowledge check | 10 min |
| **Total** | **150 min (2.5 hours)** |

## Next

Day 2: Application management — Deployments, ReplicaSets, rollout strategies, scaling, ConfigMaps and Secrets.

---

**Environment note:** This guide is designed for a local k3d cluster. Some implementation details (such as the exact control-plane topology, networking implementation and k9s shortcuts) can differ by cluster and software version. Use kubectl explain and k9s built-in help as the source of truth for your installed versions.
